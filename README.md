# Jenkins Metrics Aggregation Plugin

[![Jenkins Plugin Installs](https://img.shields.io/jenkins/plugin/i/metrics-aggregation.svg?color=red)](https://plugins.jenkins.io/metrics-aggregation)
[![GitHub Actions](https://github.com/jenkinsci/metrics-aggregation-plugin/workflows/GitHub%20CI/badge.svg)](https://github.com/jenkinsci/metrics-aggregation-plugin/actions)
[![CodeQL](https://github.com/jenkinsci/metrics-aggregation-plugin/workflows/CodeQL/badge.svg)](https://github.com/jenkinsci/metrics-aggregation-plugin/actions/workflows/codeql.yml)

The Jenkins Metrics Aggregation plugin collects the metrics of the files of a build from several other plugins
(code coverage, static analysis, source control) and shows them together: in an overview, a treemap, a scatter plot,
and a table. So you can see all the metrics of a file at once, e.g., the coverage, the complexity, the number of
warnings, and the number of authors. Additionally, the trend charts of these plugins are shown side by side in a
dashboard of tiles.

![Insights tab](images/overview.png)

## Usage

The plugin requires no configuration and no pipeline step: the metrics are computed on demand from the results
that are already recorded by the supported plugins. Each build with such results gets two new tabs:

- **Insights** (URL `insights`): the metrics of the files of the build.
- **Trends** (URL `trends`): the trend charts of all supported plugins as tiles of a dashboard.

All settings (selected metrics, thresholds, filters, columns, and the layout of the dashboard) are stored in the
local storage of your browser, so they are used for all builds and jobs.

### Insights tab

The side panel of the tab contains the following views:

#### Overview

The start page of the tab summarizes the metrics of the whole project in cards:

- **Files**: the number of all files, of the source files (files with coverage or software metrics), and of the files
  with warnings. Click a number to open the table of files with the corresponding filter. The card also shows the
  number of plugins that provide metrics for this build: hover the number to see their names, click it to open the log
  messages with the details of each plugin.
- **Repository**: the number of distinct authors and commits of the project (if a source control plugin provides
  these values).
- **Coverage**: a ring for each coverage metric (line, branch, mutation, ...) with the covered and the missed items.
  The colors of the rings are configurable in the app bar: **Green from** and **Red from** define the coverage from
  which on a result is considered best or worst (default 90% and 70%).
- **Software Metrics**: the total value and the worst value of each software metric (lines of code, complexity, ...).
- One card for each plugin with file metrics (e.g., warnings, authors, commits, code churn): the total value, the
  number of affected files, and the worst file.

#### Treemap

![Treemap](images/treemap.png)

The treemap shows the folders and files of the project as nested rectangles. Folders with a single subfolder are
merged (e.g., `src/main/java`). You can select in the app bar:

- **Metric**: the metric that defines the color of a rectangle (from red, the worst value, to green, the best value).
- **Aggregation**: the value of a folder or file: the overall value, or the maximum or minimum of the values of all
  its methods, classes, or files.
- **Size**: the metric that defines the size of a rectangle (e.g., the lines of code), or a constant size.
- **Green from** and **Red from**: the thresholds of the colors. By default, 90% and 70% are used for percentages,
  otherwise the best and worst value of all files.

Click a folder or file to zoom in, and use the breadcrumb below the treemap to zoom out again. If you click a file, then
a link to the details of this file is shown above the treemap.

#### Scatter Plot

![Scatter plot](images/scatter.png)

The scatter plot shows one point for each file. You can select the metrics of the **X-Axis** and **Y-Axis**, the
**Aggregation** of the values (overall, maximum, or minimum of all methods or classes of a file), and the metric that
defines the **Size** of the points. By default, the line coverage is shown against the cyclomatic complexity. So you
can find files that are complex and badly tested at a glance.

#### Files

![Table of files](images/files.png)

The table shows one row for each file and one column for each metric. You can sort the table by any column and
search for files. If the coverage plugin reports the packages of the files (e.g., the Java packages), the column
**Package** is shown instead of the column **Folder** (both columns can be selected in the dialog **Columns**).

- **Filter the files**: show all files, the source files only (files with coverage or software metrics), or the
  files with warnings. The source files are shown by default.
- **Filter by metrics**: show only the files whose metrics satisfy an expression, e.g., `LOC > 100 and LINE < 50`.
  Compare a metric with a number (`>`, `>=`, `<`, `<=`, `=`, `!=`) and combine the comparisons with `and`, `or`,
  `not`, and parentheses. The names of the metrics are the names in the help dialog of the filter (e.g., `LINE`,
  `LOC`, `CYCLOMATIC_COMPLEXITY`, `WARNINGS`), percentages are values between 0 and 100. A comparison is not
  satisfied if the file has no value for the metric (use `not WARNINGS > 0` to find the files without warnings).
  Clear the filter with the cross in the input or with the Escape key.
- **Select the columns**: the dialog **Columns** shows all metrics in groups (coverage, software metrics, and
  one group for each source of file metrics). You can toggle individual metrics or whole groups, or switch back to
  the default metrics.

#### Details of a file

Click the name of a file in the table (or a file in the scatter plot or the worst files of the overview) to open the
details of this file. In the treemap, click a file and then the link above the treemap:

- **Metrics**: the values of all metrics of the file.
- **Methods**: the methods of the file with their metrics. Click the line of a method to show it in the source code. If
  software metrics have been recorded for the methods, then these methods are shown together with their coverage. The
  coverage of lambdas and anonymous classes is part of the method that contains them. Otherwise, the methods of the
  coverage reports are shown.
  The column **CRAP** (Change Risk Anti-Patterns) shows the risk of changing a method: a complex method without tests has
  a high value. The coverage plugin provides this value for all methods of coverage reports that contain the complexity.
  Values greater than 30 are highlighted.
  Select the visible columns with the dialog **Columns**, in the same way as in the table of files. The selection of the
  methods is stored separately and used for all files. If there is not enough space for the selected columns, then the
  less important ones are hidden.
- **Source code**: the source code of the file. It is available only if one of the steps `recordMetrics`,
  `recordCoverage`, or `recordIssues` stored the file in the build (see the option `sourceCodeRetention` of these
  steps). By default, the source code is stored for the last build only.
  The warnings, the coverage of the lines, and the mutations that have not been killed are shown in the source code if the
  corresponding plugins are installed. Use the checkboxes above the source code to show or hide the
  results of each plugin, they stay visible while the page is scrolled.

#### Log Messages

The log shows the information and error messages of the aggregation: the number of files of each plugin, and the
paths that have been mapped to the paths of other plugins (see below). Errors are, e.g., files with the same path in
several modules, or a coverage metric of a file that is reported by several coverage results.
If there were errors, the side panel shows their number as a red badge of the log messages.

### Trends tab

![Trends dashboard](images/trends.png)

The trends tab shows the trend charts of all supported plugins as tiles in a grid, similar to the widgets on the home
screen of an iPad. Each tile has a size of 1×1, 2×1, or 2×2 cells. The cells keep their proportions on all screens:
the wider the screen, the more columns are shown.

- Click the title of a tile to open the details of the results (e.g., the coverage tab of the build).
- Click a point of a chart to open the corresponding build.
- Click an entry of the legend to show or hide a series of the chart. This selection is stored for each tile.
- Select the number of **Builds** of the charts in the app bar (default 50).

By default, the dashboard shows the coverage of each coverage result, the lines of code, the complexity, the number of
tests, and the warnings of all static analysis tools. Additional charts are available for the software metrics, for
each static analysis tool, and for the new versus fixed warnings of each tool.

A chart is available as soon as at least two builds have results. If there is no such chart, the trends tab is hidden.

#### Customizing the dashboard

![Customizing the dashboard](images/trends-customize.png)

Click **Customize** to change the dashboard. In this mode, each tile shows the plugin that provides the chart and
some additional buttons:

- Select the size of a tile with the buttons **1×1**, **2×1**, and **2×2** in its header.
- Remove a tile with the button **✕**.
- Drag a tile to move it to another position.
- Click **Reset** to restore the default charts, sizes, and order.
- Click **Add Chart** to open the gallery of all charts that are not shown yet.

![Adding a chart](images/trends-gallery.png)

The gallery shows one chart at a time as a preview with the data of the build. Browse the charts with the arrow
buttons, the arrow keys, the dots below the preview, or by swiping. Filter the charts by their source with the buttons
at the top, select the size of the tile, and click **Add to Dashboard**. The gallery stays open and shows the next
chart, so you can add several charts one after another. Click **Done** to leave the customize mode.

## Supported metrics sources

The metrics are collected from the following plugins. Install the plugins that you are using in your builds.

| Plugin                                                                    | Metrics                                                                                                       |
|---------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| [Coverage](https://github.com/jenkinsci/coverage-plugin)                  | Code coverage (line, branch, instruction, ...), mutation coverage, tests, software metrics (lines of code, complexity, ...) |
| [Warnings Next Generation](https://github.com/jenkinsci/warnings-ng-plugin) | Number of warnings and errors of all static analysis results                                                  |
| [JUnit](https://github.com/jenkinsci/junit-plugin)                        | Number of tests and test success rate of each test class                                                      |
| This plugin (step `recordMetrics`)                                        | Software metrics of `metrics.xml` files (lines of code, NCSS, complexity, cohesion, ...)                     |
| [Forensics API](https://github.com/jenkinsci/forensics-api-plugin) (e.g., with [Git Forensics](https://github.com/jenkinsci/git-forensics-plugin)) | Number of authors, number of commits, and code churn                                                          |

The trend charts are currently provided by this plugin (software metrics recorded with `recordMetrics`, e.g., lines of
code and complexity), the JUnit plugin (passed, skipped, and failed tests, duration of the tests),
the coverage plugin (coverage and software metrics), the warnings plugin (warnings by severity, new versus fixed
warnings), and the forensics plugins (files, lines of code and churn, added and deleted lines, authors and commits).

The providers of the JUnit plugin are part of this plugin. The providers of all other plugins are part of these plugins
themselves: they depend optionally on this plugin and contribute the extension points `MetricsProvider` and
`TrendChartProvider`. So you need a recent version of these plugins: the Forensics API plugin (since version 4.2001), the
coverage plugin, and the warnings plugin.

The files of the different plugins are matched by their paths relative to the workspace. Please note:

- The coverage plugin reports paths relative to the workspace only if it finds the source files of the coverage
  reports (see the `sourceDirectories` property of the `recordCoverage` step). Otherwise, a file might be shown twice.
- The JUnit plugin reports the names of the test classes only. The tests of the class `edu.hm.FooTest` are therefore
  reported for the file `edu/hm/FooTest.java`, which is mapped to the path in the workspace if another plugin reports
  this file (e.g., the forensics plugins). If the JUnit reports are recorded with the coverage plugin as well, the
  tests of the coverage plugin are used.
- The forensics plugins report paths relative to the root of the repository. So the repository needs to be checked
  out into the root of the workspace.

## Recording software metrics

The step `recordMetrics` reads the software metrics of `metrics.xml` files (the same format as the parser `METRICS` of
the coverage plugin) and stores them in the build. The metrics are then
shown in the views of this plugin. The step can be used in pipelines and in freestyle jobs (post-build action
**Record software metrics**):

```groovy
recordMetrics pattern: '**/target/metrics.xml'
```

| Parameter             | Description                                                                                     |
|-----------------------|-------------------------------------------------------------------------------------------------|
| `pattern`             | Ant-style pattern of the files to parse, relative to the workspace (default: `**/metrics.xml`) |
| `ignoreParsingErrors` | Skip the parts of a file that cannot be parsed instead of aborting the step                     |
| `failOnError`         | Set the result of the step to failure if errors are reported, e.g., if no files are found       |
| `enabledForFailure`   | Record the metrics for failed builds as well                                                    |
| `skipSymbolicLinks`   | Do not follow symbolic links while scanning the workspace                                       |
| `sourceCodeEncoding`  | Encoding of the source code files (default: the encoding of the agent)                          |
| `sourceDirectories`   | Additional folders with the source code files, e.g., `[[path: 'src/main/java']]`                 |
| `sourceCodeRetention` | Which builds keep their source code files: `NEVER`, `LAST_BUILD` (default), `EVERY_BUILD`, or `MODIFIED` |

The step stores the source code files of the metrics in the central source code store of the build (provided by the
[Prism API](https://github.com/jenkinsci/prism-api-plugin) plugin). This store is shared with the other plugins, e.g.,
the coverage and the warnings plugins: a file that has already been stored by another plugin is stored only once.
The paths in the `metrics.xml` files can be absolute, relative to the workspace, or relative to one of the source
directories. They are made relative to the workspace, so they match the files of the other plugins.

## Adding a metrics source

The metrics are stored in the model of the [coverage-model](https://github.com/jenkinsci/coverage-model) library
(provided by the [coverage-model-api](https://github.com/jenkinsci/coverage-model-api-plugin) plugin). A plugin can
provide additional metrics by implementing the extension point
[`MetricsProvider`](src/main/java/io/jenkins/plugins/metrics/model/MetricsProvider.java):

- Create a tree of `Node` instances that contains a `FileNode` for each file with the values of the metrics.
- The relative paths of the files must be relative to the workspace, the name of each file must be the file name
  of its path.
- Each metric should be reported by exactly one provider.

A plugin can provide trend charts for the trends tab by implementing the extension point
[`TrendChartProvider`](src/main/java/io/jenkins/plugins/metrics/model/TrendChartProvider.java):

- Return a [`TrendChartDefinition`](src/main/java/io/jenkins/plugins/metrics/model/TrendChartDefinition.java) for each
  chart of a build: a stable ID, a name, the default size, whether the chart is shown by default, and the URL of the
  details relative to the build.
- Return a chart only if at least two builds have results, see `TrendChartProvider#hasMultipleResults`.
- The model of a chart is a `LinesChartModel` of
  [echarts-build-trends](https://github.com/uhafner/echarts-build-trends), it is created only when the tile is
  shown.

Please feel free to open a pull request for adding your plugin to the above list.

-------------------------------------------------------
This plugin was initially created as part of the master thesis of Andreas Pabst at the University of Applied
Sciences, Munich. It has been rewritten based on the coverage model in version 2.

All source code is licensed under the MIT license.
