package smartstock;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SqliteTest {
  @TempDir Path dir;

  @Test
  void originalServiceChecks() throws Exception {
    ServiceTest.main(new String[0]);
  }

  @Test
  void migrationPreservesLegacyRecordsOnRepeatedLaunches() throws Exception {
    Path legacy = dir.resolve("workspace.dat");
    Store expected;
    try (var old = new FileStorage(legacy)) {
      var app = new InventoryService(old);
      setup(app);
      var order = new LinkedHashMap<String, Integer>();
      order.put("EL-1002", 2);
      order.put("EL-1001", 3);
      app.sale(order, "Card");
      app.setWorkspace("Migrated workspace");
      expected = old.load();
    }
    byte[] snapshot = Files.readAllBytes(legacy);
    for (int i = 0; i < 2; i++) {
      try (var storage = new SqliteStorage(dir.resolve("workspace.sqlite"), legacy);
          var db = storage.connect()) {
        Store actual = storage.load();
        assertEquals(expected.accounts, actual.accounts);
        assertEquals(expected.categories, actual.categories);
        assertEquals(expected.suppliers, actual.suppliers);
        assertEquals(expected.products, actual.products);
        assertEquals(expected.transactions, actual.transactions);
        assertEquals(expected.audit, actual.audit);
        assertEquals(expected.workspace, actual.workspace);
        assertEquals(expected.sequence, actual.sequence);
        assertTrue(actual.demo);
        SqliteStorage.validate(db);
      }
    }
    assertArrayEquals(snapshot, Files.readAllBytes(legacy));
  }

  @Test
  void controlledDatabaseFailureRollsBackPurchaseAndAudit() throws Exception {
    try (var storage = open();
        var db = storage.connect();
        var sql = db.createStatement()) {
      var app = new InventoryService(storage);
      setup(app);
      int count = app.transactions().size();
      int audits = app.audits().size();
      int first = app.product("EL-1001").stock();
      int second = app.product("EL-1002").stock();
      sql.execute(
          """
          CREATE TRIGGER controlled_failure BEFORE INSERT ON purchase_items
          WHEN NEW.position=1 BEGIN SELECT RAISE(ABORT,'controlled test failure'); END
          """);
      var order = new LinkedHashMap<String, Integer>();
      order.put("EL-1001", 4);
      order.put("EL-1002", 2);
      assertThrows(BusinessException.class, () -> app.purchase(order, "S0"));
      assertEquals(count, app.transactions().size());
      assertEquals(audits, app.audits().size());
      assertEquals(first, app.product("EL-1001").stock());
      assertEquals(second, app.product("EL-1002").stock());
      try (var rows =
          sql.executeQuery(
              "SELECT (SELECT COUNT(*) FROM purchases),(SELECT COUNT(*) FROM purchase_items)")) {
        assertTrue(rows.next());
        assertEquals(0, rows.getInt(1));
        assertEquals(0, rows.getInt(2));
      }
      assertEquals(first, storage.load().products.get("EL-1001").stock());
      SqliteStorage.validate(db);
      sql.execute("DROP TRIGGER controlled_failure");
      assertEquals(15_400, app.purchase(order, "S0").total());
      assertEquals(first + 4, app.product("EL-1001").stock());
      SqliteStorage.validate(db);
    }
  }

  @Test
  void exactDepletionAndHistoricalPricesSurviveRestart() throws Exception {
    long sold;
    try (var storage = open()) {
      var app = new InventoryService(storage);
      setup(app);
      Product p = app.product("EL-1002");
      sold = app.sale(Map.of(p.id(), p.stock()), "Card").total();
      app.saveProduct(
          false, new Product(p.id(), p.name(), p.category(), p.supplier(), 500, 799, 0, 8, false));
    }
    try (var storage = open()) {
      var app = new InventoryService(storage);
      app.login("admin", "automated-password".toCharArray());
      assertEquals(0, app.product("EL-1002").stock());
      assertTrue(
          app.transactions().stream()
              .filter(t -> t.type() == MovementType.SALE)
              .anyMatch(t -> t.total() == sold));
      assertEquals(0, app.revenue(LocalDate.now().plusDays(1), LocalDate.now().plusDays(1)));
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UPDATE products SET stock=-1",
        "UPDATE products SET stock=1000001",
        "UPDATE products SET cost=-1",
        "UPDATE products SET price=100000001",
        "UPDATE products SET price=10.5",
        "UPDATE products SET reorder=-1",
        "UPDATE products SET active=0 WHERE stock>0",
        "UPDATE products SET name=NULL",
        "UPDATE products SET name=' '",
        "UPDATE products SET category='missing'",
        "UPDATE products SET supplier='missing'",
        "UPDATE products SET id='el-1002' WHERE id='EL-1001'",
        "UPDATE users SET role='OWNER'",
        "UPDATE users SET active=4",
        "UPDATE audit_logs SET actor='missing'",
        "UPDATE stock_movements SET product='missing'",
        "UPDATE stock_movements SET delta=0",
        "UPDATE stock_movements SET kind='OTHER'",
        "DELETE FROM users",
        "DELETE FROM categories",
        "DELETE FROM suppliers",
        "DELETE FROM sales",
        "DELETE FROM products"
      })
  void databaseRejectsInvalidRecords(String mutation) throws Exception {
    try (var storage = open();
        var db = storage.connect();
        var sql = db.createStatement()) {
      setup(new InventoryService(storage));
      assertThrows(SQLException.class, () -> sql.executeUpdate(mutation));
      SqliteStorage.validate(db);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"=1+1", "+1", "-1", "@SUM(A1)", "\tword", "\rword", "\nword", "  =1+1"})
  void csvNeutralizesFormulaPrefixes(String value) {
    assertTrue(Window.csv(value).startsWith("\"'"));
  }

  @Test
  void preparedStatementsStoreSqlLikeTextVerbatim() throws Exception {
    try (var storage = open()) {
      var app = new InventoryService(storage);
      setup(app);
      String name = "Parts'); DROP TABLE users; --";
      app.saveCategory(null, name);
      assertTrue(storage.load().categories.values().stream().anyMatch(c -> c.name().equals(name)));
      assertEquals(1, storage.load().accounts.size());
    }
  }

  @Test
  void secondWriterRejectedUntilWorkspaceCloses() {
    try (var storage = open()) {
      assertThrows(BusinessException.class, this::open);
    }
    try (var storage = open()) {
      assertTrue(new InventoryService(storage).needsSetup());
    }
  }

  @Test
  void invalidDatabasePathReportsFailure() throws Exception {
    Path regular = Files.writeString(dir.resolve("file"), "unchanged");
    assertThrows(
        BusinessException.class,
        () -> new SqliteStorage(regular.resolve("workspace.sqlite"), null));
    assertEquals("unchanged", Files.readString(regular));
  }

  @Test
  void passwordSaltIsUnique() {
    var first = Security.create("one", "One", Role.STAFF, "same-secret".toCharArray(), true);
    var second = Security.create("two", "Two", Role.STAFF, "same-secret".toCharArray(), true);
    assertNotEquals(first.salt(), second.salt());
    assertNotEquals(first.hash(), second.hash());
    assertTrue(Security.verify(first, "same-secret".toCharArray()));
  }

  @Test
  void customPurchaseCostPersistsAndInvalidCostRollsBack() throws Exception {
    try (var storage = open()) {
      var app = new InventoryService(storage);
      setup(app);
      int before = app.product("EL-1001").stock();
      assertThrows(
          BusinessException.class,
          () -> app.purchase(Map.of("EL-1001", 2), "S0", Map.of("EL-1001", -1L)));
      assertEquals(before, app.product("EL-1001").stock());
      var purchase = app.purchase(Map.of("EL-1001", 2), "S0", Map.of("EL-1001", 1111L));
      assertEquals(2222, purchase.total());
      assertTrue(storage.load().transactions.contains(purchase));
    }
  }

  private SqliteStorage open() {
    return new SqliteStorage(dir.resolve("workspace.sqlite"), null);
  }

  private static void setup(InventoryService app) {
    app.setup(
        "admin",
        "Demo administrator",
        "automated-password".toCharArray(),
        "Quality workspace",
        true);
  }
}
