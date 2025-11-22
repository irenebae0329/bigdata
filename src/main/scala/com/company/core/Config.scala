package com.company.core

import com.typesafe.config.{Config, ConfigFactory}
import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path}

import java.io.InputStreamReader
import java.net.URI
import java.nio.charset.StandardCharsets
import scala.collection.JavaConverters._
import scala.util.control.NonFatal

final case class SparkSettings(appName: String, master: Option[String], configs: Map[String, String])
final case class JobSettings(inputTable: String, outputTable: String, options: Map[String, String])

object AppConfig extends Logging {
  private val DefaultHdfsConfigPath = "hdfs:///user/application.conf"

  private val config: Config = {
    val fallbackConfig = ConfigFactory.load()
    val hdfsPath = sys.props
      .get("config.hdfs.path")
      .orElse(sys.env.get("CONFIG_HDFS_PATH"))
      .getOrElse(DefaultHdfsConfigPath)

    loadFromHdfs(hdfsPath) match {
      case Some(hdfsConfig) =>
        logger.info(s"Loaded application configuration from HDFS path: $hdfsPath")
        hdfsConfig.withFallback(fallbackConfig).resolve()
      case None =>
        fallbackConfig
    }
  }

  private def loadFromHdfs(path: String): Option[Config] = {
    try {
      val uri = URI.create(path)
      val hadoopConf = new Configuration()
      val fs = FileSystem.get(uri, hadoopConf)
      val hdfsPath = new Path(uri)

      if (!fs.exists(hdfsPath)) {
        logger.warn(s"HDFS config path does not exist: $path. Falling back to local configuration.")
        None
      } else {
        val inputStream = fs.open(hdfsPath)
        val reader = new InputStreamReader(inputStream, StandardCharsets.UTF_8)
        try {
          Some(ConfigFactory.parseReader(reader))
        } finally {
          reader.close()
        }
      }
    } catch {
      case NonFatal(e) =>
        logger.warn(s"Failed to load configuration from HDFS path: $path. Falling back to local configuration.", e)
        None
    }
  }

  object spark {
    private val sparkConfig = config.getConfig("app.spark")

    val appName: String = sparkConfig.getString("appName")
    val master: Option[String] =
      if (sparkConfig.hasPath("master")) Option(sparkConfig.getString("master")) else None
    val configs: Map[String, String] =
      if (sparkConfig.hasPath("config")) {
        val configNode = sparkConfig.getConfig("config")
        configNode.entrySet().asScala.map { entry =>
          val key: String = entry.getKey
          key -> configNode.getString(key)
        }.toMap[String, String]
      } else Map.empty[String, String]

    def toSettings: SparkSettings = SparkSettings(appName, master, configs)
  }

  def jobSettings(jobName: String): Option[JobSettings] =
    if (config.hasPath(s"app.jobs.$jobName")) {
      val jobConfig = config.getConfig(s"app.jobs.$jobName")
      val inputTable = jobConfig.getString("inputTable")
      val outputTable = jobConfig.getString("outputTable")
      val options: Map[String, String] =
        if (jobConfig.hasPath("options")) {
          val optionConfig = jobConfig.getConfig("options")
          optionConfig.entrySet().asScala.map { entry =>
            val key: String = entry.getKey
            key -> optionConfig.getString(key)
          }.toMap[String, String]
        } else Map.empty[String, String]
      Some(JobSettings(inputTable, outputTable, options))
    } else None

  def raw: Config = config
}
