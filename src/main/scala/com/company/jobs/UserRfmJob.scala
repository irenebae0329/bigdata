package com.company.jobs

import com.company.models.{EcommerceEvent, UserRfmMetrics}
import org.apache.spark.sql.{Dataset, SaveMode}
import org.apache.spark.sql.functions._

class UserRfmJob extends SparkJob {
  override val name: String = "user-rfm"
  override val description: String = "Compute user RFM metrics from ecommerce events"

  override def run(jobArgs: Array[String]): Unit = withSpark { implicit spark =>
    import spark.implicits._

    val jobConfig = config.getOrElse(throw new IllegalArgumentException(s"No config found for job '$name'"))

    val purchaseDf = spark
      .table(jobConfig.inputTable)
      .filter($"event_type" === "purchase")
      .select(
        $"event_time".cast("string").as("event_time"),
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
      .filter($"price".isNotNull && $"user_id".isNotNull)

    val events: Dataset[EcommerceEvent] = purchaseDf.drop("main_category").as[EcommerceEvent]

    val snapshotDateCol = jobConfig.options.get("snapshotDate")
      .map(date => to_date(lit(date)))
      .getOrElse(current_date())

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

    val rfmStats = events
      .withColumn("event_ts", to_timestamp($"event_time"))
      .groupBy($"user_id")
      .agg(
        max($"event_ts").as("last_purchase_ts"),
        min($"event_ts").as("first_purchase_ts"),
        count(lit(1)).as("frequency_cnt"),
        sum($"price").as("monetary_amt")
      )
      .withColumn("snapshot_date", snapshotDateCol)
      .withColumn("last_purchase_time", date_format($"last_purchase_ts", "yyyy-MM-dd HH:mm:ss"))
      .withColumn("first_purchase_time", date_format($"first_purchase_ts", "yyyy-MM-dd HH:mm:ss"))
      .withColumn("recency_days", datediff($"snapshot_date", to_date($"last_purchase_ts")))
      .withColumn("dt", $"snapshot_date")
      .select(
        $"snapshot_date".cast("date"),
        $"user_id",
        $"recency_days".cast("int"),
        $"frequency_cnt".cast("int"),
        $"monetary_amt".cast("double"),
        $"last_purchase_time",
        $"first_purchase_time",
        $"dt".cast("date")
      )
      .as[UserRfmMetrics]

    rfmStats
      .write
      .format("hive")
      .mode(saveMode)
      .insertInto(jobConfig.outputTable)
  }
}
