package com.company.jobs

import org.apache.spark.sql.functions.{col, count, sum}

import scala.util.Try

class TestSparkConnectionJob extends SparkJob {
  override val name: String = "test-job"
  override val description: String =
    "Runs a lightweight Spark action to verify cluster connectivity."

  override def run(jobArgs: Array[String]): Unit = withSpark { spark =>
    val targetCount = jobArgs.headOption
      .flatMap(arg => Try(arg.toLong).toOption)
      .getOrElse(1000L)
      .max(1L)

    val frame = spark.range(targetCount).withColumn("value", col("id") * 2)

    val metrics = frame.agg(
      count("*").as("total_rows"),
      sum("value").as("sum_value")
    ).collect()(0)

    val totalRows = metrics.getAs[Long]("total_rows")
    val sumValue = metrics.getAs[Long]("sum_value")

    logger.info(s"Test job completed. total_rows=$totalRows, sum_value=$sumValue")
  }
}

