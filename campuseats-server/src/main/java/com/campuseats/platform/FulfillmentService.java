package com.campuseats.platform;

import static com.campuseats.common.BusinessException.require;

import com.campuseats.business.QuotaService;
import com.campuseats.common.Hashes;
import com.campuseats.infra.Db;
import com.campuseats.security.Actor;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FulfillmentService {
  private final Db db;
  private final PlatformScope scope;
  private final PlatformOrderEvents orderEvents;
  private final QuotaService quotas;
  private final Clock clock;
  private final com.campuseats.security.RateLimits limits;
  private final SecureRandom random = new SecureRandom();

  public FulfillmentService(
      Db db,
      PlatformScope scope,
      PlatformOrderEvents orderEvents,
      QuotaService quotas,
      Clock clock,
      com.campuseats.security.RateLimits limits) {
    this.db = db;
    this.scope = scope;
    this.orderEvents = orderEvents;
    this.quotas = quotas;
    this.clock = clock;
    this.limits = limits;
  }

  public List<Map<String, Object>> orders(Long store) {
    return orders(store, null);
  }

  public List<Map<String, Object>> orders(Long store, Long beforeId) {
    return orders(store, beforeId, null);
  }

  public List<Map<String, Object>> orders(Long store, Long beforeId, Integer limit) {
    int pageLimit = ListLimit.resolve(limit);
    require(beforeId == null || beforeId > 0, 400, "INVALID_CURSOR", "分页游标须为正整数");
    Actor a = Actor.current();
    String where;
    var args = new ArrayList<Object>();
    if (a.type().equals("USER")) {
      where = "o.user_id=?";
      args.add(a.id());
    } else if (a.role().equals("DELIVERER")) {
      require(a.campusId() != null, 403, "FORBIDDEN", "无配送校区");
      where = "o.courier_id=? AND o.campus_id=?";
      args.add(a.id());
      args.add(a.campusId());
    } else {
      require(store != null, 400, "STORE_REQUIRED", "请选择店铺");
      scope.merchant(store, false);
      where = "o.store_id=?";
      args.add(store);
    }
    if (beforeId != null) {
      where += " AND o.id<?";
      args.add(beforeId);
    }
    args.add(pageLimit);
    // Bound the order page before metadata joins; join reordering can otherwise scan all history.
    var rows =
        db.rows(
            "SELECT o.*,s.name store_name,c.name campus_name FROM (SELECT o.* FROM orders o WHERE "
                + where
                + " ORDER BY o.id DESC LIMIT ?) o JOIN store s ON s.id=o.store_id JOIN campus c ON"
                + " c.id=o.campus_id ORDER BY o.id DESC",
            args.toArray());
    decorateAll(rows, a);
    return rows;
  }

  public Map<String, Object> detail(long id) {
    var row = scope.order(id, false);
    var store = scope.store(Db.id(row, "store_id"), false);
    row.put("store_name", store.get("name"));
    var actor = Actor.current();
    decorateAll(List.of(row), actor);
    if (actor.type().equals("USER")) {
      row.put("campus_name", store.get("campus_name"));
      var items = db.rows(
          "SELECT i.request_id,d.name,i.quantity FROM aftersale_item i"
              + " JOIN order_detail d ON d.id=i.detail_id WHERE d.order_id=? ORDER BY d.id",
          id);
      @SuppressWarnings("unchecked")
      var refunds = (List<Map<String, Object>>) row.get("refunds");
      for (var refund : refunds) {
        var requestId = refund.get("aftersale_id");
        refund.put("items", requestId == null
            ? ((List<?>) row.get("details")).stream().map(detail -> {
                var fields = (Map<?, ?>) detail;
                return Map.of("name", fields.get("name"), "quantity", fields.get("number"));
              }).toList()
            : items.stream().filter(item -> requestId.equals(item.get("request_id")))
                .map(item -> Map.of("name", item.get("name"), "quantity", item.get("quantity")))
                .toList());
      }
    }
    return row;
  }

  private void decorateAll(List<Map<String, Object>> rows, Actor a) {
    if (rows.isEmpty()) return;
    var ids = rows.stream().map(r -> Db.id(r, "id")).toList();
    var details = grouped("order_detail", ids);
    var deliveries = grouped("delivery_task", ids);
    var aftersales = grouped("aftersale", ids);
    var refunds = grouped("refund_request", ids);
    var reviews = grouped("review", ids);
    boolean student = a.type().equals("USER");
    var stages = student
        ? db.named.queryForList(
            "SELECT order_id,stage,deadline_at FROM order_stage WHERE order_id IN (:ids)",
            Map.of("ids", ids)).stream()
            .collect(java.util.stream.Collectors.toMap(r -> Db.id(r, "order_id"), r -> r))
        : Map.<Long, Map<String, Object>>of();
    var at = LocalDateTime.now(clock);
    for (var row : rows) {
      long id = Db.id(row, "id");
      row.remove("pickup_hash");
      row.remove("request_hash");
      if (student) {
        var stage = stages.get(id);
        if (stage != null) {
          var deadline = stage.get("deadline_at") == null ? null : Db.time(stage.get("deadline_at"));
          row.put("stage", stage.get("stage"));
          row.put("stage_deadline_at", deadline);
          row.put("stage_overdue", deadline != null && !at.isBefore(deadline));
        }
      } else {
        row.remove("pickup_code");
        row.remove("pickup_point");
      }
      row.put("details", details.getOrDefault(id, List.of()));
      var own = deliveries.getOrDefault(id, List.of());
      row.put("delivery", own.isEmpty() ? null : own.getFirst());
      row.put("aftersales", aftersales.getOrDefault(id, List.of()));
      row.put("refunds", refunds.getOrDefault(id, List.of()));
      row.put("reviewed", reviews.containsKey(id));
      if (a.role().equals("DELIVERER")) {
        row.keySet()
            .retainAll(
                Set.of(
                    "id",
                    "number",
                    "status",
                    "version",
                    "store_id",
                    "campus_id",
                    "store_name",
                    "campus_name",
                    "fulfillment",
                    "ready",
                    "order_time",
                    "building_name",
                    "phone",
                    "address",
                    "room",
                    "consignee",
                    "delivery_started_at",
                    "delivery_time",
                    "completed_at",
                    "delivery_overdue",
                    "courier_id",
                    "delivery",
                    "details"));
        if (Db.integer(row, "status") >= 5)
          for (String field : List.of("phone", "address", "room", "consignee")) row.remove(field);
        @SuppressWarnings("unchecked")
        var safeDetails = (List<Map<String, Object>>) row.get("details");
        safeDetails.forEach(
            d -> d.keySet().retainAll(Set.of("id", "name", "number", "image", "dish_flavor")));
      }
    }
  }

  private Map<Long, List<Map<String, Object>>> grouped(String table, List<Long> ids) {
    var rows =
        db.named.queryForList(
            "SELECT * FROM " + table + " WHERE order_id IN (:ids) ORDER BY id", Map.of("ids", ids));
    var result = new HashMap<Long, List<Map<String, Object>>>();
    for (var row : rows) {
      row.remove("lease_token");
      result.computeIfAbsent(Db.id(row, "order_id"), ignored -> new ArrayList<>()).add(row);
    }
    return result;
  }

  @Transactional
  public void reminder(long id) {
    Actor a = Actor.user();
    var order = scope.order(id, false);
    int status = Db.integer(order, "status");
    require(status >= 2 && status <= 4, 409, "ORDER_STATE", "当前订单不支持催单");
    limits.check("reminder:" + a.id() + ":" + id, 1, 60);
    orderEvents.append(id, "ORDER_REMINDER");
    scope.audit("ORDER_REMINDER", id, Db.id(order, "store_id"), "用户催单");
  }

  @Transactional
  public Map<String, Object> action(long id, String action, PlatformCommands.Action input) {
    lockOrderCouriers(id, action.equals("assign") ? input.courierId() : null);
    var o = scope.order(id, true);
    Actor a = Actor.current();
    int status = Db.integer(o, "status");
    long store = Db.id(o, "store_id");
    require(Db.id(o, "version") == input.version(), 409, "VERSION_CONFLICT", "订单状态已变化");
    if (Set.of("ready", "publish", "assign", "pickup", "complete").contains(action))
      requireNoCancellation(id);
    switch (action) {
      case "accept" -> {
        scope.merchant(store, false);
        require(status == 2, 409, "ORDER_STATE", "仅待接单订单可接单");
        quotas.transition(id, true);
        db.update("UPDATE orders SET status=3,version=version+1 WHERE id=?", id);
      }
      case "reject", "cancel" -> {
        if (a.type().equals("USER")) require(status == 2, 409, "ORDER_STATE", "用户仅能直接取消待接单订单");
        else {
          scope.merchant(store, false);
          require(
              status == 2 || status == 3 && !Db.bool(o, "ready"), 409, "ORDER_STATE", "当前不能直接取消");
        }
        require(
            input.reason() != null && !input.reason().isBlank(), 400, "REASON_REQUIRED", "请填写取消原因");
        cancelPaid(o, input.reason());
      }
      case "ready" -> {
        scope.merchant(store, false);
        require(status == 3 && !Db.bool(o, "ready"), 409, "ORDER_STATE", "订单尚未接单或已备餐完成");
        String code =
            o.get("fulfillment").equals("PICKUP")
                ? String.format("%08d", random.nextInt(100000000))
                : null;
        db.update(
            "UPDATE orders SET ready=true,pickup_code=?,pickup_hash=?,version=version+1 WHERE id=?",
            code,
            code == null ? null : Hashes.sha256(id + ":" + code),
            id);
      }
      case "publish", "assign" -> {
        scope.merchant(store, false);
        require(
            status == 3 && Db.bool(o, "ready") && o.get("fulfillment").equals("DELIVERY"),
            409,
            "ORDER_STATE",
            "仅备餐完成的配送订单可派送");
        var task = db.one("SELECT * FROM delivery_task WHERE order_id=? FOR UPDATE", id);
        require(
            task == null || task.get("state").equals("OPEN"), 409, "DELIVERY_CLAIMED", "任务已被领取");
        if (task == null)
          db.update(
              "INSERT INTO delivery_task(order_id,campus_id) VALUES(?,?)", id, o.get("campus_id"));
        if (action.equals("assign")) {
          require(
              input.courierId() != null
                  && db.count(
                          "SELECT COUNT(*) FROM employee WHERE id=? AND role='DELIVERER' AND"
                              + " status=1 AND accepting_tasks=true AND campus_id=?",
                          input.courierId(),
                          o.get("campus_id"))
                      == 1,
              400,
              "INVALID_COURIER",
              "请选择本校区启用的配送员");
          require(
              db.update(
                      "UPDATE delivery_task SET courier_id=?,state='ASSIGNED',version=version+1"
                          + " WHERE order_id=? AND state='OPEN'",
                      input.courierId(),
                      id)
                  == 1,
              409,
              "DELIVERY_CLAIMED",
              "任务已被领取");
          db.update("UPDATE orders SET courier_id=? WHERE id=?", input.courierId(), id);
        }
        db.update("UPDATE orders SET version=version+1 WHERE id=?", id);
      }
      case "pickup" -> {
        scope.courier(Db.id(o, "campus_id"));
        require(
            status == 3 && Objects.equals(o.get("courier_id"), a.id()),
            409,
            "ORDER_STATE",
            "无可取餐配送任务");
        require(
            db.update(
                    "UPDATE delivery_task SET state='PICKED',version=version+1 WHERE order_id=? AND"
                        + " courier_id=? AND state='ASSIGNED'",
                    id,
                    a.id())
                == 1,
            409,
            "DELIVERY_STATE",
            "配送任务已变化");
        db.update(
            "UPDATE orders SET status=4,delivery_started_at=?,version=version+1 WHERE id=?",
            now(),
            id);
      }
      case "complete" -> {
        scope.courier(Db.id(o, "campus_id"));
        require(status == 4, 409, "ORDER_STATE", "订单尚未取餐");
        db.update(
            "UPDATE delivery_task SET state='COMPLETED',version=version+1 WHERE order_id=? AND"
                + " courier_id=?",
            id,
            a.id());
        db.update(
            "UPDATE orders SET status=5,completed_at=?,delivery_time=?,version=version+1 WHERE"
                + " id=?",
            now(),
            now(),
            id);
      }
      case "unassign" -> {
        scope.platform();
        require(status == 3, 409, "ORDER_STATE", "取餐后不能撤回配送分配");
        require(
            db.update(
                    "UPDATE delivery_task SET courier_id=NULL,state='OPEN',version=version+1 WHERE"
                        + " order_id=? AND state='ASSIGNED'",
                    id)
                == 1,
            409,
            "DELIVERY_STATE",
            "任务未分配");
        db.update("UPDATE orders SET courier_id=NULL,version=version+1 WHERE id=?", id);
      }
      default -> require(false, 400, "INVALID_ACTION", "不支持的订单操作");
    }
    orderEvents.append(id, "ORDER_" + action.toUpperCase(Locale.ROOT));
    scope.audit(
        "ORDER_" + action.toUpperCase(Locale.ROOT),
        id,
        store,
        Objects.toString(input.reason(), "状态更新"));
    return detail(id);
  }

  @Transactional
  public Map<String, Object> reassign(long id, PlatformCommands.Reassign input) {
    scope.platform();
    lockOrderCouriers(id, input.courierId());
    String reason = input.reason().trim();
    var order = scope.order(id, true);
    require(Db.id(order, "version") == input.version(), 409, "VERSION_CONFLICT", "订单状态已变化，请刷新");
    int status = Db.integer(order, "status");
    require(
        "DELIVERY".equals(order.get("fulfillment"))
            && (status == 3 && Db.bool(order, "ready") || status == 4)
            && order.get("courier_id") != null,
        409,
        "ORDER_STATE",
        "仅已分配或配送中的配送订单可改派");
    requireNoCancellation(id);
    var courier = db.one("SELECT * FROM employee WHERE id=? FOR SHARE", input.courierId());
    require(
        courier != null
            && "DELIVERER".equals(courier.get("role"))
            && Db.integer(courier, "status") == 1
            && Db.bool(courier, "accepting_tasks")
            && Objects.equals(courier.get("campus_id"), order.get("campus_id"))
            && !Objects.equals(input.courierId(), order.get("courier_id")),
        400,
        "INVALID_COURIER",
        "请选择本校区启用的其他配送员");
    var task = db.one("SELECT * FROM delivery_task WHERE order_id=? FOR UPDATE", id);
    String expected = status == 4 ? "PICKED" : "ASSIGNED";
    require(
        task != null
            && expected.equals(task.get("state"))
            && Objects.equals(task.get("courier_id"), order.get("courier_id")),
        409,
        "DELIVERY_STATE",
        "配送任务已变化，请刷新");
    db.update(
        "UPDATE delivery_task SET courier_id=?,version=version+1 WHERE order_id=?",
        input.courierId(),
        id);
    db.update("UPDATE orders SET courier_id=?,version=version+1 WHERE id=?", input.courierId(), id);
    long store = Db.id(order, "store_id");
    scope.audit("ORDER_REASSIGN", id, store, reason);
    // Reasons may use all 200 audit characters; keep assignment metadata in a separate row.
    scope.audit(
        "DELIVERY_REASSIGN",
        id,
        store,
        "courier=" + order.get("courier_id") + "->" + input.courierId() + ";state=" + expected);
    orderEvents.append(id, "ORDER_REASSIGNED");
    return detail(id);
  }

  @Transactional
  public Map<String, Object> exceptionCancel(long id, PlatformCommands.ExceptionCancel input) {
    scope.platform();
    String reason = input.reason().trim();
    var order = scope.order(id, true);
    require(Db.id(order, "version") == input.version(), 409, "VERSION_CONFLICT", "订单状态已变化，请刷新");
    int status = Db.integer(order, "status");
    require(
        "DELIVERY".equals(order.get("fulfillment"))
            && (status == 3 && Db.bool(order, "ready") || status == 4),
        409,
        "ORDER_STATE",
        "仅已备餐或配送中的配送订单可异常取消");
    require(
        Db.id(order, "reserved_refund_cents") == 0
            && db.count(
                    "SELECT COUNT(*) FROM aftersale WHERE order_id=? AND state"
                        + " IN('PENDING','ESCALATED','APPROVED')",
                    id)
                == 0,
        409,
        "AFTERSALE_PENDING",
        "请先处理当前售后申请或退款任务");
    db.update(
        "UPDATE orders SET status=6,cancel_time=?,cancel_reason=?,version=version+1 WHERE id=?",
        now(),
        reason,
        id);
    db.update("UPDATE delivery_task SET state='CANCELLED',version=version+1 WHERE order_id=?", id);
    reserveCancellationRefund(order);
    long store = Db.id(order, "store_id");
    scope.audit("ORDER_EXCEPTION_CANCEL", id, store, reason);
    scope.audit(
        "DELIVERY_EXCEPTION_CANCEL",
        id,
        store,
        "courier="
            + order.get("courier_id")
            + "->"
            + order.get("courier_id")
            + ";status="
            + status
            + "->6");
    orderEvents.append(id, "ORDER_EXCEPTION_CANCELLED");
    return detail(id);
  }

  /** Return failures normally so the failed-attempt counter is committed. */
  @Transactional
  public Map<String, Object> verify(long id, PlatformCommands.Action input) {
    var o = scope.order(id, true);
    scope.merchant(Db.id(o, "store_id"), false);
    requireNoCancellation(id);
    require(
        Db.id(o, "version") == input.version()
            && Db.integer(o, "status") == 3
            && Db.bool(o, "ready")
            && o.get("fulfillment").equals("PICKUP"),
        409,
        "ORDER_STATE",
        "当前订单不能核销");
    require(Db.integer(o, "pickup_attempts") < 5, 429, "PICKUP_LOCKED", "核销错误次数过多，请平台重置");
    boolean valid =
        input.code() != null && Hashes.sha256(id + ":" + input.code()).equals(o.get("pickup_hash"));
    if (!valid) {
      db.update("UPDATE orders SET pickup_attempts=pickup_attempts+1 WHERE id=?", id);
      return Map.of("verified", false, "remaining", 4 - Db.integer(o, "pickup_attempts"));
    }
    db.update(
        "UPDATE orders SET"
            + " status=5,completed_at=?,pickup_hash=NULL,pickup_code=NULL,version=version+1 WHERE"
            + " id=?",
        now(),
        id);
    orderEvents.append(id, "ORDER_COMPLETED");
    scope.audit("PICKUP_VERIFY", id, Db.id(o, "store_id"), "自取核销完成");
    return Map.of("verified", true);
  }

  private void requireNoCancellation(long order) {
    require(
        db.count(
                "SELECT COUNT(*) FROM aftersale WHERE order_id=? AND kind='CANCEL' AND state"
                    + " IN('PENDING','ESCALATED')",
                order)
            == 0,
        409,
        "CANCELLATION_PENDING",
        "请先处理用户的取消申请");
  }

  @Transactional
  public void resetCode(long id) {
    scope.platform();
    var o = scope.order(id, true);
    require(
        Db.integer(o, "status") == 3
            && Db.bool(o, "ready")
            && o.get("fulfillment").equals("PICKUP"),
        409,
        "ORDER_STATE",
        "当前不能重置核销码");
    String code = String.format("%08d", random.nextInt(100000000));
    db.update(
        "UPDATE orders SET pickup_attempts=0,pickup_code=?,pickup_hash=?,version=version+1 WHERE"
            + " id=?",
        code,
        Hashes.sha256(id + ":" + code),
        id);
    scope.audit("PICKUP_RESET", id, Db.id(o, "store_id"), "平台重置核销码");
  }

  public List<Map<String, Object>> pool() {
    Actor a = Actor.employee();
    require(a.campusId() != null, 403, "FORBIDDEN", "无配送校区");
    scope.courier(a.campusId());
    return db.rows(
        "SELECT t.id,t.order_id,t.version,s.name store_name,o.building_name,o.ready FROM"
            + " delivery_task t JOIN orders o ON o.id=t.order_id JOIN store s ON s.id=o.store_id"
            + " WHERE t.campus_id=? AND t.state='OPEN' AND o.status=3 AND NOT EXISTS (SELECT 1"
            + " FROM aftersale a WHERE a.order_id=o.id AND a.kind='CANCEL' AND a.state"
            + " IN('PENDING','ESCALATED')) ORDER BY t.id LIMIT 100",
        a.campusId());
  }

  @Transactional
  public void claim(long task, long version) {
    var initial = db.one("SELECT order_id,campus_id FROM delivery_task WHERE id=?", task);
    require(initial != null, 404, "NOT_FOUND", "任务不存在");
    Actor a = scope.courier(Db.id(initial, "campus_id"));
    var courier = db.one("SELECT * FROM employee WHERE id=? FOR UPDATE", a.id());
    require(
        courier != null
            && Db.integer(courier, "status") == 1
            && Db.bool(courier, "accepting_tasks")
            && "DELIVERER".equals(courier.get("role"))
            && Objects.equals(courier.get("campus_id"), initial.get("campus_id")),
        409,
        "COURIER_UNAVAILABLE",
        "当前未接收新配送任务");
    var o = db.one("SELECT * FROM orders WHERE id=? FOR UPDATE", initial.get("order_id"));
    require(Db.integer(o, "status") == 3, 409, "ORDER_STATE", "订单已不能配送");
    requireNoCancellation(Db.id(o, "id"));
    require(
        db.update(
                "UPDATE delivery_task SET courier_id=?,state='ASSIGNED',version=version+1 WHERE"
                    + " id=? AND state='OPEN' AND version=?",
                a.id(),
                task,
                version)
            == 1,
        409,
        "DELIVERY_CLAIMED",
        "任务已被抢走或状态变化");
    db.update("UPDATE orders SET courier_id=?,version=version+1 WHERE id=?", a.id(), o.get("id"));
    orderEvents.append(Db.id(o, "id"), "DELIVERY_ASSIGNED");
    scope.audit("DELIVERY_CLAIM", Db.id(o, "id"), Db.id(o, "store_id"), "配送员抢单");
  }

  private void lockOrderCouriers(long order, Long target) {
    var initial = scope.order(order, false);
    var ids = new TreeSet<Long>();
    if (initial.get("courier_id") != null) ids.add(Db.id(initial, "courier_id"));
    if (target != null) ids.add(target);
    for (long id : ids) db.one("SELECT id FROM employee WHERE id=? FOR UPDATE", id);
    var current = db.one("SELECT courier_id FROM orders WHERE id=?", order);
    require(
        Objects.equals(current.get("courier_id"), initial.get("courier_id")),
        409,
        "VERSION_CONFLICT",
        "配送归属已变化，请刷新");
  }

  public void cancelPaid(Map<String, Object> o, String reason) {
    long id = Db.id(o, "id");
    require(
        db.count(
                "SELECT COUNT(*) FROM aftersale WHERE order_id=? AND state"
                    + " IN('PENDING','ESCALATED','APPROVED')",
                id)
            == 0,
        409,
        "AFTERSALE_PENDING",
        "请先处理当前售后申请");
    int status = Db.integer(o, "status");
    require(status == 2 || status == 3, 409, "ORDER_STATE", "当前订单不可取消");
    if (status == 2) quotas.transition(id, false);
    db.update(
        "UPDATE orders SET status=6,cancel_time=?,cancel_reason=?,version=version+1 WHERE id=?",
        now(),
        reason,
        id);
    db.update("UPDATE delivery_task SET state='CANCELLED',version=version+1 WHERE order_id=?", id);
    reserveCancellationRefund(o);
  }

  private void reserveCancellationRefund(Map<String, Object> o) {
    long id = Db.id(o, "id");
    long amount =
        Db.id(o, "paid_cents") - Db.id(o, "refunded_cents") - Db.id(o, "reserved_refund_cents");
    if (amount > 0) {
      db.update(
          "UPDATE orders SET reserved_refund_cents=reserved_refund_cents+? WHERE id=?", amount, id);
      db.insert(
          "INSERT INTO refund_request(order_id,store_id,amount_cents,next_attempt_at,created_at)"
              + " VALUES(?,?,?,?,?)",
          id,
          o.get("store_id"),
          amount,
          now(),
          now());
    }
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }
}
