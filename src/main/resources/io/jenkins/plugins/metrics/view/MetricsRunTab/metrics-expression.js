/**
 * Parser for the expressions that filter the files of the metrics table, e.g., {@code LOC > 100 and LINE < 50}.
 *
 * <p>Grammar (keywords and metric names are case-insensitive):</p>
 * <pre>
 *     expression := and ( ( "or" | "||" ) and )*
 *     and        := unary ( ( "and" | "&&" ) unary )*
 *     unary      := ( "not" | "!" ) unary | primary
 *     primary    := "(" expression ")" | METRIC operator NUMBER
 *     operator   := ">" | ">=" | "<" | "<=" | "=" | "==" | "!="
 * </pre>
 *
 * <p>A comparison is not satisfied if the file has no value for the metric. The values of percentages are between 0
 * and 100, like the values shown in the table.</p>
 */
const MetricsExpression = (function () {
    const COMPARATORS = {
        '>': (value, limit) => value > limit,
        '>=': (value, limit) => value >= limit,
        '<': (value, limit) => value < limit,
        '<=': (value, limit) => value <= limit,
        '=': (value, limit) => value === limit,
        '==': (value, limit) => value === limit,
        '!=': (value, limit) => value !== limit
    };
    const KEYWORDS = {and: 'and', '&&': 'and', or: 'or', '||': 'or', not: 'not', '!': 'not'};
    const TOKEN_PATTERN = /\s*(?:(>=|<=|!=|==|&&|\|\||[><=!()])|(-?\d+(?:[.,]\d+)?)|([A-Za-z_][A-Za-z0-9_]*)|(\S))/y;

    /**
     * An error in an expression. The key identifies the message, the detail is the part of the expression that caused
     * the error.
     */
    class ExpressionError extends Error {
        constructor(key, detail) {
            super(key + (detail ? ': ' + detail : ''));
            this.key = key;
            this.detail = detail || '';
        }
    }

    function tokenize(text) {
        const tokens = [];
        TOKEN_PATTERN.lastIndex = 0;
        while (TOKEN_PATTERN.lastIndex < text.length) {
            const match = TOKEN_PATTERN.exec(text);
            if (!match) {
                break; // trailing whitespace
            }
            if (match[1]) {
                tokens.push(KEYWORDS[match[1]] ? {type: KEYWORDS[match[1]]} : {type: 'symbol', text: match[1]});
            }
            else if (match[2]) {
                tokens.push({type: 'number', text: match[2], value: parseFloat(match[2].replace(',', '.'))});
            }
            else if (match[3]) {
                const keyword = KEYWORDS[match[3].toLowerCase()];
                tokens.push(keyword ? {type: keyword} : {type: 'name', text: match[3]});
            }
            else if (match[4]) {
                throw new ExpressionError('unexpected', match[4]);
            }
        }
        return tokens;
    }

    /**
     * Parses the specified expression.
     *
     * @param {String} text the expression
     * @param {Array<String>} metrics the names of the metrics that can be used in the expression
     * @return {Function} a predicate that gets a function that returns the value of a metric (or undefined if there is
     *         no value) and returns whether the expression is satisfied
     * @throws {ExpressionError} if the expression is invalid
     */
    function parse(text, metrics) {
        const names = new Map(metrics.map(metric => [metric.toUpperCase(), metric]));
        const tokens = tokenize(text);
        let position = 0;

        function peek() {
            return tokens[position];
        }

        function describe(token) {
            if (!token) {
                return '';
            }
            return token.text || token.type;
        }

        function next(expectedType, key) {
            const token = tokens[position];
            if (!token || token.type !== expectedType) {
                throw new ExpressionError(token ? key : 'incomplete', describe(token));
            }
            position++;
            return token;
        }

        function parseExpression() {
            let left = parseAnd();
            while (peek() && peek().type === 'or') {
                position++;
                const first = left;
                const second = parseAnd();
                left = valueOf => first(valueOf) || second(valueOf);
            }
            return left;
        }

        function parseAnd() {
            let left = parseUnary();
            while (peek() && peek().type === 'and') {
                position++;
                const first = left;
                const second = parseUnary();
                left = valueOf => first(valueOf) && second(valueOf);
            }
            return left;
        }

        function parseUnary() {
            if (peek() && peek().type === 'not') {
                position++;
                const operand = parseUnary();
                return valueOf => !operand(valueOf);
            }
            return parsePrimary();
        }

        function parsePrimary() {
            const token = peek();
            if (token && token.type === 'symbol' && token.text === '(') {
                position++;
                const expression = parseExpression();
                const closing = peek();
                if (!closing || closing.type !== 'symbol' || closing.text !== ')') {
                    throw new ExpressionError(closing ? 'parenthesis' : 'incomplete', describe(closing));
                }
                position++;
                return expression;
            }
            return parseComparison();
        }

        function parseComparison() {
            const name = next('name', 'metric');
            const metric = names.get(name.text.toUpperCase());
            if (!metric) {
                throw new ExpressionError('unknown', name.text);
            }
            const operator = peek();
            if (!operator || operator.type !== 'symbol' || !COMPARATORS[operator.text]) {
                throw new ExpressionError(operator ? 'operator' : 'incomplete', describe(operator));
            }
            position++;
            const limit = next('number', 'number').value;
            const compare = COMPARATORS[operator.text];

            return valueOf => {
                const value = valueOf(metric);
                return value !== undefined && compare(value, limit);
            };
        }

        if (tokens.length === 0) {
            return () => true;
        }
        const predicate = parseExpression();
        if (position < tokens.length) {
            throw new ExpressionError('unexpected', describe(tokens[position]));
        }
        return predicate;
    }

    return {parse: parse, ExpressionError: ExpressionError};
})();
