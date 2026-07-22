name := "xml-parser-demo"

version := "1.0"

scalaVersion := "2.13.16"

libraryDependencies ++= Seq(
  "org.typelevel" %% "cats-core" % "2.12.0",
  "org.scalatest" %% "scalatest" % "3.2.19" % Test,
)

// Give the JVM enough headroom for the perf test.
// Streaming parses stay small, but a batch of concurrent ones adds up.
run / javaOptions ++= Seq("-Xmx1g", "-XX:+UseG1GC")
run / fork := true
run / connectInput := true

// Tests fork to isolate JVM state; run serially so ParallelValidator /
// StreamingDownloader tests don't fight each other over threads or ports.
Test / fork := true
Test / javaOptions ++= Seq("-Xmx1g")
Test / parallelExecution := false

// Discoverable main classes for `sbt runMain`
Compile / mainClass := Some("apps.Demo")

// scoverage report is written under target/scala-2.13/scoverage-report/
coverageMinimumStmtTotal := 80
coverageFailOnMinimum := false

// One-word shortcuts. Run these from the sbt shell (`sbt demo`) or via
// the checked-in IntelliJ Run Configurations under `.run/`.
addCommandAlias("demo",          "runMain apps.Demo")
addCommandAlias("gen",           "runMain apps.XmlGenerator")
addCommandAlias("scenarios",     "runMain apps.ScenarioGenerator")
addCommandAlias("perf",          "runMain apps.PerformanceTest")
addCommandAlias("worst",         "runMain apps.WorstCasePerformanceTest")
addCommandAlias("cov",           ";clean;coverage;test;coverageReport")

