package com.company.core

import org.apache.spark.sql.SparkSession

trait SparkSessionProvider extends Logging {
  lazy val spark: SparkSession = {
    val settings = AppConfig.spark.toSettings
    val builder = SparkSession.builder().appName(settings.appName)

    settings.master.foreach(builder.master)
    settings.configs.foreach { case (key, value) => builder.config(key, value) }

    val session = builder.enableHiveSupport().getOrCreate()
    logger.info(s"SparkSession initialized with appName=${settings.appName}")
    session
  }
}
