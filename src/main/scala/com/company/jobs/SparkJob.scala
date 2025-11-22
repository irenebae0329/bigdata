package com.company.jobs

import com.company.core.{AppConfig, Logging, SparkSessionProvider}
import org.apache.spark.sql.SparkSession

trait SparkJob extends Logging with SparkSessionProvider {
  def name: String
  def description: String
  def run(jobArgs: Array[String]): Unit

  protected def withSpark(f: SparkSession => Unit): Unit = {
    val session = spark
    logger.info(s"Starting job '$name'")
    f(session)
    logger.info(s"Completed job '$name'")
  }

  protected def config = AppConfig.jobSettings(name)
}
