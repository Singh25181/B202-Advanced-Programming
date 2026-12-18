package smartstock;

import java.nio.file.*;
import java.time.*;
import java.util.*;

public final class ServiceTest {
  static int count;

  static void test(String name, Runnable r) {
    try {
      r.run();
      count++;
      System.out.println("PASS: " + name);
    } catch (Throwable e) {
      throw new AssertionError(name, e);
    }
  }

  static void ok(boolean v) {
    if (!v) throw new AssertionError("Expected true");
  }

  static void reject(Runnable r) {
    try {
      r.run();
      throw new AssertionError("Expected rejection");
    } catch (BusinessException expected) {
    }
  }

  static char[] pw(String s) {
    return s.toCharArray();
  }

  public static void main(String[] args) throws Exception {
    Path temp = Files.createTempDirectory("smartstock-test");
    Path file = temp.resolve("workspace.dat");
    try (FileStorage storage = new FileStorage(file)) {
      InventoryService s = new InventoryService(storage);
      test("Fresh workspace", () -> ok(s.needsSetup()));
      test(
          "Reject short username",
          () -> reject(() -> s.setup("a", "Admin", pw("testpass123"), "Warehouse", false)));
      test(
          "Reject short password",
          () -> reject(() -> s.setup("admin", "Admin", pw("short"), "Warehouse", false)));
      test(
          "Setup administrator",
          () -> {
            s.setup("admin", "Admin", pw("testpass123"), "Warehouse", false);
            ok(s.admin());
          });
      test(
          "Cannot repeat setup",
          () -> reject(() -> s.setup("admin2", "Admin", pw("testpass123"), "Warehouse", false)));
      test("Empty inventory", () -> ok(s.products().isEmpty()));
      test("Create category", () -> s.saveCategory(null, "Accessories"));
      String c = s.categories().get(0).id();
      test("Duplicate category rejected", () -> reject(() -> s.saveCategory(null, "accessories")));
      test(
          "Update category",
          () -> {
            s.saveCategory(c, "Computer accessories");
            ok(s.categoryName(c).equals("Computer accessories"));
          });
      test("Invalid supplier email", () -> reject(() -> s.saveSupplier(null, "Vendor", "bad", "")));
      test("Create supplier", () -> s.saveSupplier(null, "Vendor", "sales@example.com", "12345"));
      String v = s.suppliers().get(0).id();
      test("Duplicate supplier", () -> reject(() -> s.saveSupplier(null, "vendor", "", "")));
      test("Create second supplier", () -> s.saveSupplier(null, "Other vendor", "", ""));
      String v2 = s.suppliers().get(s.suppliers().size() - 1).id();
      Product p = new Product("A-01", "Cable", c, v, 400, 1000, 10, 4, true);
      test(
          "Create product and opening movement",
          () -> {
            s.saveProduct(true, p);
            ok(s.product("A-01").stock() == 10 && s.transactions().size() == 1);
          });
      test("Duplicate SKU", () -> reject(() -> s.saveProduct(true, p)));
      test(
          "Negative cost",
          () ->
              reject(
                  () ->
                      s.saveProduct(true, new Product("A-02", "Bad", c, v, -1, 100, 0, 1, true))));
      test(
          "Negative quantity",
          () ->
              reject(
                  () ->
                      s.saveProduct(true, new Product("A-02", "Bad", c, v, 1, 100, -1, 1, true))));
      test(
          "Unknown category",
          () ->
              reject(
                  () ->
                      s.saveProduct(
                          true, new Product("A-02", "Bad", "missing", v, 1, 100, 0, 1, true))));
      test("Used category protected", () -> reject(() -> s.removeCategory(c)));
      test("Used supplier protected", () -> reject(() -> s.removeSupplier(v)));
      test("Opening inventory value", () -> ok(s.stockValue() == 4000));
      test(
          "Edit product does not bypass stock ledger",
          () -> {
            s.saveProduct(false, new Product("A-01", "Cable 2m", c, v, 400, 1000, 99, 4, true));
            ok(s.product("A-01").stock() == 10);
          });
      test("Invalid payment method", () -> reject(() -> s.sale(Map.of("A-01", 1), "Unknown")));
      test("Empty sales rejected", () -> reject(() -> s.sale(Map.of(), "Cash")));
      test("Excess stock rejected", () -> reject(() -> s.sale(Map.of("A-01", 11), "Cash")));
      test("Zero sale quantity rejected", () -> reject(() -> s.sale(Map.of("A-01", 0), "Cash")));
      test(
          "Sale stock and totals",
          () -> {
            Transaction t = s.sale(Map.of("A-01", 6), "Cash");
            ok(t.total() == 6000 && s.product("A-01").stock() == 4);
          });
      test("Low stock threshold", () -> ok(s.lowStock().size() == 1));
      test(
          "Multi-line sale rollback",
          () -> {
            Map<String, Integer> m = new LinkedHashMap<>();
            m.put("A-01", 1);
            m.put("missing", 1);
            int n = s.transactions().size();
            reject(() -> s.sale(m, "Cash"));
            ok(s.product("A-01").stock() == 4 && s.transactions().size() == n);
          });
      test("Wrong supplier rejected", () -> reject(() -> s.purchase(Map.of("A-01", 2), v2)));
      test(
          "Purchase replenishment",
          () -> {
            Transaction t = s.purchase(Map.of("A-01", 8), v);
            ok(t.total() == 3200 && s.product("A-01").stock() == 12);
          });
      test("No low stock after replenishment", () -> ok(s.lowStock().isEmpty()));
      test("Revenue by date", () -> ok(s.revenue(LocalDate.now(), LocalDate.now()) == 6000));
      test(
          "Future revenue zero",
          () -> ok(s.revenue(LocalDate.now().plusDays(1), LocalDate.now().plusDays(2)) == 0));
      test("Adjustment reason mandatory", () -> reject(() -> s.adjust("A-01", 0, "")));
      test(
          "Archive with positive stock rejected",
          () ->
              reject(
                  () ->
                      s.saveProduct(
                          false, new Product("A-01", "Cable", c, v, 400, 1000, 0, 4, false))));
      test(
          "Stock adjustment recorded",
          () -> {
            s.adjust("A-01", 0, "Damaged stock");
            ok(s.product("A-01").stock() == 0);
          });
      test(
          "Archive zero stock",
          () -> {
            s.saveProduct(false, new Product("A-01", "Cable", c, v, 400, 1000, 0, 4, false));
            ok(!s.product("A-01").active());
          });
      test("Archived purchase rejected", () -> reject(() -> s.purchase(Map.of("A-01", 1), v)));
      test(
          "Reactivate product",
          () -> s.saveProduct(false, new Product("A-01", "Cable", c, v, 400, 1000, 0, 4, true)));
      test("Receive stock after activation", () -> s.purchase(Map.of("A-01", 5), v));
      test(
          "Create staff account",
          () -> s.saveAccount("staff", "Staff", Role.STAFF, pw("staffpass123"), true, true));
      test(
          "Self-demotion rejected",
          () ->
              reject(() -> s.saveAccount("admin", "Admin", Role.STAFF, new char[0], true, false)));
      test(
          "Password stored as derived hash",
          () -> ok(!s.accounts().get(0).hash().contains("testpass123")));
      test(
          "Invalid login",
          () -> {
            s.logout();
            reject(() -> s.login("admin", pw("wrong")));
          });
      test("Unauthenticated access rejected", () -> reject(s::products));
      test(
          "Staff sign in",
          () -> {
            s.login("staff", pw("staffpass123"));
            ok(!s.admin());
          });
      test("Staff cannot modify products", () -> reject(() -> s.saveProduct(true, p)));
      test("Staff cannot purchase", () -> reject(() -> s.purchase(Map.of("A-01", 1), v)));
      test("Staff cannot view accounts", () -> reject(s::accounts));
      test("Staff cannot view audit", () -> reject(s::audits));
      test(
          "Staff can sell",
          () -> {
            s.sale(Map.of("A-01", 1), "Card");
            ok(s.product("A-01").stock() == 4);
          });
      test("Staff sees own sales only", () -> ok(s.transactions().size() == 1));
      test(
          "Change password invalid old rejected",
          () -> reject(() -> s.changePassword(pw("wrong"), pw("newpass123"))));
      test(
          "Change password",
          () -> {
            s.changePassword(pw("staffpass123"), pw("newpass123"));
            s.logout();
            s.login("staff", pw("newpass123"));
          });
      test(
          "Old password invalid",
          () -> {
            s.logout();
            reject(() -> s.login("staff", pw("staffpass123")));
          });
      test("Admin login", () -> s.login("admin", pw("testpass123")));
      test(
          "Disable staff",
          () -> s.saveAccount("staff", "Staff", Role.STAFF, new char[0], false, false));
      test(
          "Disabled login rejected",
          () -> {
            s.logout();
            reject(() -> s.login("staff", pw("newpass123")));
            s.login("admin", pw("testpass123"));
          });
      test("Audit records present", () -> ok(s.audits().size() >= 15));
      test(
          "Workspace rename",
          () -> {
            s.setWorkspace("Central warehouse");
            ok(s.workspace().equals("Central warehouse"));
          });
      test("Decimal precision", () -> ok(InventoryService.cents("12.34") == 1234));
      test(
          "Excess decimal precision rejected",
          () -> reject(() -> InventoryService.cents("12.345")));
      test("Invalid integer rejected", () -> reject(() -> InventoryService.number("1.5")));
      test(
          "Unused supplier removal",
          () -> {
            s.removeSupplier(v2);
            ok(s.suppliers().size() == 1);
          });
      test("Concurrent workspace lock", () -> reject(() -> new FileStorage(file)));
      test(
          "CSV quoting and injection defence",
          () ->
              ok(
                  Window.csv("=1+1").equals("\"'=1+1\"")
                      && Window.csv("a\"b").equals("\"a\"\"b\"")));
    }
    try (FileStorage storage = new FileStorage(file)) {
      InventoryService s = new InventoryService(storage);
      test(
          "Persistence and reopening",
          () -> {
            s.login("admin", pw("testpass123"));
            ok(
                s.workspace().equals("Central warehouse")
                    && s.product("A-01").stock() == 4
                    && s.transactions().size() == 6);
          });
    }
    test(
        "Failed save does not publish change",
        () -> {
          Storage failing =
              new Storage() {
                Store state = new Store();
                int n;

                public Store load() {
                  return state;
                }

                public void save(Store s) {
                  if (n++ > 0) throw new BusinessException("Test failure");
                  state = s.copy();
                }
              };
          InventoryService s = new InventoryService(failing);
          s.setup("admin", "Admin", pw("testpass123"), "Test", false);
          reject(() -> s.saveCategory(null, "No commit"));
          ok(s.categories().isEmpty());
        });
    test(
        "Demonstration seed consistency",
        () -> {
          InventoryService s = new InventoryService(new MemoryStorage());
          s.setup("admin", "Admin", pw("testpass123"), "Demo", true);
          ok(
              s.products().size() == 12
                  && s.revenue(LocalDate.now().minusDays(6), LocalDate.now()) > 0
                  && s.products().stream().allMatch(p -> p.stock() >= 0));
        });
    System.out.println("Total passed: " + count);
  }
}
