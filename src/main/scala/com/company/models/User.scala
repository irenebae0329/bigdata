package com.company.models

import java.sql.Date

final case class EcommerceEvent(
  event_time: String,
  event_type: String,
  product_id: String,
  category_id: String,
  category_code: String,
  brand: String,
  price: Double,
  user_id: String,
  user_session: String
)

final case class UserRfmMetrics(
  snapshot_date: Date,
  user_id: String,
  recency_days: Int,
  frequency_cnt: Int,
  monetary_amt: Double,
  last_purchase_time: String,
  first_purchase_time: String,
  dt: Date
)
