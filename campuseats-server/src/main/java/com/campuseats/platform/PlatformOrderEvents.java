package com.campuseats.platform;

import com.campuseats.infra.Db;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The outbox, stage snapshot and inbox must commit with the order change. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class PlatformOrderEvents {
  private final Db db;
  private final FulfillmentStages stages;
  private final BusinessMessages messages;

  public PlatformOrderEvents(Db db, FulfillmentStages stages, BusinessMessages messages) {
    this.db = db;
    this.stages = stages;
    this.messages = messages;
  }

  public void append(long order, String type) {
    append(order, type, null);
  }

  public void append(long order, String type, Long refundId) {
    var ownership = db.one("SELECT store_id,campus_id FROM orders WHERE id=?", order);
    long event =
        db.insert(
            "INSERT INTO"
                + " outbox_event(event_type,aggregate_id,payload,next_attempt_at,created_at,store_id,campus_id)"
                + " VALUES(?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,?,?)",
            type,
            order,
            "{\"orderId\":\"" + order + "\",\"type\":\"" + type + "\"}",
            ownership.get("store_id"),
            ownership.get("campus_id"));
    stages.sync(order);
    messages.publish(event, order, type, refundId);
  }
}
