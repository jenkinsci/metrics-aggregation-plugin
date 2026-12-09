# Jenkins Metrics Aggregation Plugin

[![Jenkins Plugin Installs](https://img.shields.io/jenkins/plugin/i/metrics-aggregation.svg?color=red)](https://plugins.jenkins.io/metrics-aggregation)
[![GitHub Actions](https://github.com/jenkinsci/metrics-aggregation-plugin/workflows/GitHub%20CI/badge.svg)](https://github.com/jenkinsci/metrics-aggregation-plugin/actions)
[![CodeQL](https://github.com/jenkinsci/metrics-aggregation-plugin/workflows/CodeQL/badge.svg)](https://github.com/jenkinsci/metrics-aggregation-plugin/actions/workflows/codeql.yml)

The Jenkins Metrics Aggregation plugin collects the metrics of the files of a build from several other plugins
(code coverage, static analysis, source control) and shows them in a single table. So you can see all the metrics
of a file at once, e.g., the coverage, the complexity, the number of warnings, and the number of authors.

## Usage

The plugin requires no configuration and no pipeline step: the metrics are computed on demand from the results
that are already recorded by the supported plugins. Each build that has such results provides a new tab
**Insights** (URL `insights`). This tab shows a table with one row for each file and one column for each metric.

- **Filter the files**: show all files, the source files only (files with coverage or software metrics), or the
  files with warnings. The source files are shown by default.
- **Select the columns**: the dialog **Columns** shows all metrics in groups (coverage, software metrics, and
  one group for each source of file metrics). You can toggle individual metrics or whole groups, or switch back to
  the default metrics.
- The selected filter and columns are stored in your browser, so they are used for all builds.

## Supported metrics sources

The metrics are collected from the following plugins. All of them are optional dependencies: install the plugins
that you are using in your builds.

| Plugin                                                                    | Metrics                                                                                                       |
|---------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| [Coverage](https://github.com/jenkinsci/coverage-plugin)                  | Code coverage (line, branch, instruction, ...), mutation coverage, tests, software metrics (lines of code, complexity, ...) |
| [Warnings Next Generation](https://github.com/jenkinsci/warnings-ng-plugin) | Number of warnings and errors of all static analysis results                                                  |
| [Forensics API](https://github.com/jenkinsci/forensics-api-plugin) (e.g., with [Git Forensics](https://github.com/jenkinsci/git-forensics-plugin)) | Number of authors, number of commits, and code churn                                                          |

The files of the different plugins are matched by their paths relative to the workspace. Please note:

- The coverage plugin reports paths relative to the workspace only if it finds the source files of the coverage
  reports (see the `sourceDirectories` property of the `recordCoverage` step). Otherwise, a file might be shown twice.
- The forensics plugins report paths relative to the root of the repository. So the repository needs to be checked
  out into the root of the workspace.

## Adding a metrics source

The metrics are stored in the model of the [coverage-model](https://github.com/jenkinsci/coverage-model) library
(provided by the [coverage-model-api](https://github.com/jenkinsci/coverage-model-api-plugin) plugin). A plugin can
provide additional metrics by implementing the extension point
[`MetricsProvider`](src/main/java/io/jenkins/plugins/metrics/model/MetricsProvider.java):

- Create a tree of `Node` instances that contains a `FileNode` for each file with the values of the metrics.
- The relative paths of the files must be relative to the workspace, the name of each file must be the file name
  of its path.
- Each metric should be reported by exactly one provider.

Please feel free to open a pull request for adding your plugin to the above list.

-------------------------------------------------------
This plugin was initially created as part of the master thesis of Andreas Pabst at the University of Applied
Sciences, Munich. It has been rewritten based on the coverage model in version 2.

All source code is licensed under the MIT license.
