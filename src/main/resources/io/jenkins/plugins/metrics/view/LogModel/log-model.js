/*
 * Sizes the cards of the log messages so that together they fill the browser viewport (the footer stays visible). If
 * only the information messages are shown, they get the full height, otherwise each card gets half of it.
 */
(function () {
    const ERRORS_ID = 'insights-errors';
    const INFO_ID = 'insights-info';
    const MIN_LOG_HEIGHT = 150;
    const BOTTOM_MARGIN = 40;
    let resizeTimeout;

    function getFooterHeight() {
        const footer = document.querySelector('.page-footer');
        return footer ? footer.getBoundingClientRect().height : 0;
    }

    function fitLogToViewport() {
        const errors = document.getElementById(ERRORS_ID);
        const info = document.getElementById(INFO_ID);
        if (!info) {
            return;
        }

        const bottomBoundary = window.innerHeight - getFooterHeight() - BOTTOM_MARGIN;
        if (!errors) {
            info.style.height = Math.max(bottomBoundary - info.getBoundingClientRect().top, MIN_LOG_HEIGHT) + 'px';
            return;
        }

        errors.style.height = 'auto';
        info.style.height = 'auto';
        const errorsTop = errors.getBoundingClientRect().top;
        const chromeAndGap = info.getBoundingClientRect().top - errors.getBoundingClientRect().bottom;
        const half = Math.max((bottomBoundary - errorsTop - chromeAndGap) / 2, MIN_LOG_HEIGHT);
        errors.style.height = half + 'px';
        info.style.height = half + 'px';
    }

    function initialize() {
        fitLogToViewport();
        window.addEventListener('resize', function () {
            clearTimeout(resizeTimeout);
            resizeTimeout = setTimeout(fitLogToViewport, 150);
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initialize);
    }
    else {
        initialize();
    }
})();
