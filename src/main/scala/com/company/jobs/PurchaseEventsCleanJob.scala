package com.company.jobs

import org.apache.spark.sql.SaveMode
import org.apache.spark.sql.functions._

class PurchaseEventsCleanJob extends SparkJob {
  override val name: String = "purchase-events-clean"
  override val description: String = "Clean purchase events and write them to the curated Hive table"

  override def run(jobArgs: Array[String]): Unit = withSpark { implicit spark =>
    import spark.implicits._

    val jobConfig = config.getOrElse(
      throw new IllegalArgumentException(s"No config found for job '$name'")
    )

    val saveMode = jobConfig.options.get("saveMode").map(_.toLowerCase) match {
      case Some("append") => SaveMode.Append
      case Some("overwrite") => SaveMode.Overwrite
      case Some("ignore") => SaveMode.Ignore
      case Some("errorifexists") => SaveMode.ErrorIfExists
      case None => SaveMode.Overwrite
      case Some(other) =>
        logger.warn(s"Unknown saveMode '$other', falling back to Overwrite")
        SaveMode.Overwrite
    }

    val cleanedDf = spark
      .table(jobConfig.inputTable)
      .filter($"event_type" === "purchase")
      .select(
        $"event_time".cast("timestamp").as("event_time"),
        $"event_type".cast("string").as("event_type"),
        $"product_id".cast("long").as("product_id"),
        $"category_id".cast("string").as("category_id"),
        $"category_code".cast("string").as("category_code"),
        $"brand".cast("string").as("brand"),
        $"price".cast("double").as("price"),
        $"user_id".cast("long").as("user_id"),
        $"user_session".cast("string").as("user_session")
      )
      .withColumn("category_code", coalesce($"category_code", lit("unknown.unknown")))
      .withColumn("brand", lower(coalesce($"brand", lit("unknown"))))
      .withColumn("main_category", split($"category_code", "\\.").getItem(0))
      .withColumn("dt", to_date($"event_time"))
      .filter($"price".isNotNull && $"user_id".isNotNull)

    cleanedDf
      .select(
        $"event_time",
        $"event_type",
        $"product_id",
        $"category_id",
        $"category_code",
        $"brand",
        $"price",
        $"user_id",
        $"user_session",
        $"main_category",
        $"dt"
      )
      .write
      .format("hive")
      .mode(saveMode)
      .insertInto(jobConfig.outputTable)
  }
}

