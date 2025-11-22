import sbtassembly.AssemblyPlugin
import sbtassembly.AssemblyPlugin.autoImport._
import sbtassembly.MergeStrategy
import sbtassembly.PathList

ThisBuild / scalaVersion := "2.12.17"
ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / organization := "com.company"

lazy val sparkVersion = "3.5.1"

lazy val root = (project in file("."))
  .enablePlugins(AssemblyPlugin)
  .settings(
    name := "spark-jobs",
    Compile / unmanagedResourceDirectories += baseDirectory.value / "conf",
    libraryDependencies ++= Seq(
      "org.apache.spark" %% "spark-core" % sparkVersion % "provided",
      "org.apache.spark" %% "spark-sql" % sparkVersion % "provided",
      "org.apache.spark" %% "spark-hive" % sparkVersion % "provided",
      "com.typesafe" % "config" % "1.4.3",
      "mysql" % "mysql-connector-java" % "8.0.33"
    ),
    Compile / mainClass := Some("com.company.Main"),
    assembly / mainClass := Some("com.company.Main"),
    assembly / assemblyJarName := s"${name.value}-assembly-${version.value}.jar",
    assembly / assemblyMergeStrategy := {
      case PathList("META-INF", xs @ _*) => MergeStrategy.discard
      case "reference.conf" | "application.conf" => MergeStrategy.concat
      case _ => MergeStrategy.first
    }
  )
