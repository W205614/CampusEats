package com.campuseats.infra;

import static org.junit.jupiter.api.Assertions.*;

import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.toxiproxy.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.*;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.profiles.active=demo",
      "campus.jwt-secret=redis-test-only-signing-secret-at-least-32-bytes",
      "campus.demo-admin-password=RedisTest!2026",
      "campus.tasks-enabled=false",
      "campus.rate.fail-closed=true",
      "campus.rate.catalog-per-minute=16",
      "campus.rate.search-per-minute=3"
    })
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RedisFailureIntegrationTest {
  private static final String REDIS_PASSWORD = "redis-test-only";
  private static final Network network = Network.newNetwork();

  @Container
  static final MySQLContainer mysql =
      new MySQLContainer("mysql:8.4")
          .withDatabaseName("redis_failure_test")
          .withCreateContainerCmdModifier(c -> c.getHostConfig().withMemory(768L * 1024 * 1024));

  @Container static final GenericContainer<?> control = redis("control");
  @Container static final GenericContainer<?> cache = redis("cache");

  @Container
  static final ToxiproxyContainer proxy =
      new ToxiproxyContainer(
              DockerImageName.parse(
                      "ghcr.io/shopify/toxiproxy@sha256:927c797a2115a193ae3a527e5a36782b938419904ac6706ca0efa029ebea58cb")
                  .asCompatibleSubstituteFor("shopify/toxiproxy"))
          .withNetwork(network)
          .dependsOn(control, cache);

  private static Proxy controlLink;
  private static Proxy cacheLink;

  private static GenericContainer<?> redis(String alias) {
    return new GenericContainer<>("redis:7.4-alpine")
        .withNetwork(network)
        .withNetworkAliases(alias)
        .withExposedPorts(6379)
        .withCommand("redis-server", "--requirepass", REDIS_PASSWORD);
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) throws IOException {
    registry.add("spring.datasource.url", mysql::getJdbcUrl);
    registry.add("spring.datasource.username", mysql::getUsername);
    registry.add("spring.datasource.password", mysql::getPassword);
    var client = new ToxiproxyClient(proxy.getHost(), proxy.getControlPort());
    controlLink = client.createProxy("control", "0.0.0.0:8666", "control:6379");
    cacheLink = client.createProxy("cache", "0.0.0.0:8667", "cache:6379");
    channel(registry, "campus.redis.control", 8666);
    channel(registry, "campus.redis.cache", 8667);
  }

  private static void channel(DynamicPropertyRegistry registry, String prefix, int port) {
    registry.add(prefix + ".host", proxy::getHost);
    registry.add(prefix + ".port", () -> proxy.getMappedPort(port));
    registry.add(prefix + ".password", () -> REDIS_PASSWORD);
    registry.add(prefix + ".ssl", () -> false);
  }

  @TestConfiguration
  static class Configuration {
    private final RedisConfiguration.ProductionRedis redis = new RedisConfiguration.ProductionRedis();

    @Bean
    @Primary
    LettuceConnectionFactory redisConnectionFactory(Environment environment) {
      return redis.controlRedis(environment);
    }

    @Bean
    LettuceConnectionFactory cacheRedisConnectionFactory(Environment environment) {
      return redis.cacheRedis(environment);
    }

    @Bean
    @Primary
    TestClock scenarioClock() {
      return new TestClock();
    }
  }

  // Separate fixed-window budgets without speeding up the real Redis client's timeouts.
  static class TestClock extends Clock {
    private volatile Instant now = Instant.now();

    @Override
    public ZoneId getZone() {
      return ZoneId.of("Asia/Shanghai");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(now, zone);
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  enum Fault {
    SLOW, DISCONNECTED;

    AutoCloseable apply(Proxy link) throws IOException {
      if (this == SLOW) {
        return link.toxics().latency("slow-reply", ToxicDirection.DOWNSTREAM, 2_000)::remove;
      }
      link.disable();
      return link::enable;
    }
  }

  @Autowired Db db;
  @Autowired ObjectMapper mapper;
  @Autowired RedisAccess controlAccess;
  @Autowired @Qualifier("cacheRedisAccess") RedisAccess cacheAccess;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final Map<String, String> staffCredentials =
      Map.of("username", "admin", "password", "RedisTest!2026");
  private String campus;
  private String store;
  private String product;
  private String productName;

  @BeforeEach
  void createStore() throws Exception {
    clock.now = clock.now.plusSeconds(61);
    redisCommand(control, "FLUSHDB");
    redisCommand(cache, "FLUSHDB");
    String staff = token("/admin/auth/login", staffCredentials);
    campus = send("/platform/campuses", staff, null, null).ok().get(0).get("id").asString();
    productName = "Redis test " + UUID.randomUUID().toString().substring(0, 12);
    store =
        send("/platform/stores", staff,
                Map.of("campusId", campus, "name", productName, "enabled", true, "open", true,
                    "deliveryFeeCents", 0, "packagingFeeCents", 0, "hours", List.of("00:00-24:00"), "phone", ""),
                null)
            .ok().get("id").asString();
    String category =
        send("/merchant/stores/" + store + "/categories", staff,
                Map.of("name", productName, "type", 1, "sort", 1, "enabled", true), null)
            .ok().get("id").asString();
    product =
        send("/merchant/stores/" + store + "/products/DISH", staff,
                Map.of("name", productName, "categoryId", category, "price", "12.50",
                    "enabled", true, "image", "", "description", "", "flavors", List.of(), "components", List.of()), null)
            .ok().get("id").asString();
  }

  @ParameterizedTest
  @EnumSource(Fault.class)
  void coldMenuUsesDatabaseAndRepopulatesCacheAfterRecovery(Fault fault) throws Exception {
    String menu = "/user/stores/" + store + "/products";
    assertEquals("0", redisCommand(cache, "DBSIZE"));
    try (var outage = fault.apply(cacheLink)) {
      Response fallback = send(menu, null, null, null);
      assertEquals(productName, fallback.ok().get(0).get("name").asString());
      assertTrue(cacheAccess.isOpen());
      assertEquals("0", redisCommand(cache, "DBSIZE"));
      assertFalse(token("/admin/auth/login", staffCredentials).isBlank());
      assertFalse(controlAccess.isOpen());
      System.out.printf("cache %s: menu fallback %d ms%n", fault, fallback.elapsedMs());
    }
    long recovered = awaitRecovery(cacheAccess, () -> send(menu, null, null, null).ok());
    assertEquals(productName, send(menu, null, null, null).ok().get(0).get("name").asString());
    assertEquals("1", redisCommand(cache, "DBSIZE"));
    System.out.printf("cache %s: recovery %d ms%n", fault, recovered);
  }

  @ParameterizedTest
  @EnumSource(Fault.class)
  void controlOutageFailsClosedForWritesAndRetainsPublicBudgets(Fault fault) throws Exception {
    String user = token("/user/auth/demo", Map.of("account", 1));
    String cartPath = "/user/stores/" + store + "/cart";
    var cart = send(cartPath, user, null, null).ok();
    var added = send(cartPath + "/items", user,
        Map.of("cartVersion", cart.get("cartVersion").asString(), "itemType", "DISH",
            "itemId", product, "flavors", Map.of(), "delta", 1), null).ok();
    var stores = List.of(Map.of("storeId", store, "cartVersion", added.get("cartVersion").asString(),
        "fulfillment", "PICKUP"));
    var quote = send("/user/checkouts/preview", user, Map.of("stores", stores), null).ok();
    var input = Map.of("stores", stores, "quoteHash", quote.get("quoteHash").asString());
    String key = UUID.randomUUID().toString();
    long checkouts = db.count("SELECT COUNT(*) FROM checkout");
    long reserved = db.count("SELECT COALESCE(SUM(reserved),0) FROM daily_quota");
    String menu = "/user/stores/" + store + "/products";
    Response baseline = send(menu, null, null, null);
    assertEquals(productName, baseline.ok().get(0).get("name").asString());
    try (var outage = fault.apply(controlLink)) {
      Response blockedLogin = send("/admin/auth/login", null, staffCredentials, null);
      blockedLogin.rejects(503, "CONTROL_REDIS_UNAVAILABLE");
      assertTrue(controlAccess.isOpen());
      assertFalse(cacheAccess.isOpen());
      send("/user/checkouts", user, input, key).rejects(503, "CONTROL_REDIS_UNAVAILABLE");
      assertEquals(checkouts, db.count("SELECT COUNT(*) FROM checkout"));
      assertEquals(reserved, db.count("SELECT COALESCE(SUM(reserved),0) FROM daily_quota"));
      assertEquals(productName, send(menu, null, null, null).ok().get(0).get("name").asString());
      verifyBudget(menu, 14);
      verifyBudget("/user/search?campusId=" + campus, 3);
      System.out.printf("control %s: baseline menu %d ms, rejected login %d ms%n",
          fault, baseline.elapsedMs(), blockedLogin.elapsedMs());
    }
    long recovered = awaitRecovery(controlAccess, () -> {
      // Search and catalog budgets were deliberately exhausted. Probe with a bounded login.
      Response result = send("/admin/auth/login", null, staffCredentials, null);
      if (result.status() != 200) result.rejects(503, "CONTROL_REDIS_UNAVAILABLE");
    });
    assertFalse(token("/admin/auth/login", staffCredentials).isBlank());
    String checkout = send("/user/checkouts", user, input, key).ok().get("id").asString();
    assertEquals(checkout, send("/user/checkouts", user, input, key).ok().get("id").asString());
    assertEquals(checkouts + 1, db.count("SELECT COUNT(*) FROM checkout"));
    assertEquals(reserved + 1, db.count("SELECT COALESCE(SUM(reserved),0) FROM daily_quota"));
    System.out.printf("control %s: recovery %d ms, one checkout and one reservation%n", fault, recovered);
  }

  private void verifyBudget(String path, int remaining) throws Exception {
    for (int i = 0; i < remaining; i++) send(path, null, null, null).ok();
    send(path, null, null, null).rejects(429, "RATE_LIMITED");
  }

  @FunctionalInterface
  interface Probe {
    void run() throws Exception;
  }

  private static long awaitRecovery(RedisAccess access, Probe probe) throws Exception {
    long start = System.nanoTime();
    long deadline = start + Duration.ofSeconds(12).toNanos();
    do {
      Thread.sleep(1_000);
      probe.run();
      if (!access.isOpen()) return Duration.ofNanos(System.nanoTime() - start).toMillis();
    } while (System.nanoTime() < deadline);
    fail("Redis circuit did not close after restoring connectivity");
    return 0;
  }

  private String token(String path, Map<String, ?> input) throws Exception {
    return send(path, null, input, null).ok().get("token").asString();
  }

  private Response send(String path, String token, Object input, String key) throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
        .timeout(Duration.ofSeconds(4));
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (key != null) request.header("Idempotency-Key", key);
    if (input != null) request.header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(input)));
    long start = System.nanoTime();
    var result = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    return new Response(result.statusCode(), mapper.readTree(result.body()),
        Duration.ofNanos(System.nanoTime() - start).toMillis());
  }

  private static String redisCommand(GenericContainer<?> redis, String command) throws Exception {
    var result = redis.execInContainer("env", "REDISCLI_AUTH=" + REDIS_PASSWORD, "redis-cli", command);
    assertEquals(0, result.getExitCode(), result.getStderr());
    return result.getStdout().strip();
  }

  record Response(int status, JsonNode body, long elapsedMs) {
    JsonNode ok() {
      assertEquals(200, status, body::toString);
      assertEquals("OK", body.path("code").asString(), body::toString);
      return body.path("data");
    }

    void rejects(int expectedStatus, String expectedCode) {
      assertEquals(expectedStatus, status, body::toString);
      assertEquals(expectedCode, body.path("code").asString(), body::toString);
    }
  }
}
