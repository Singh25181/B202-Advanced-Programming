package smartstock;

import java.math.*;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;

final class InventoryService {
  private final Storage storage;
  private Store state;
  private String session;

  InventoryService(Storage storage) {
    this.storage = storage;
    state = storage.load();
  }

  boolean needsSetup() {
    return state.accounts.isEmpty();
  }

  Account current() {
    Account a = state.accounts.get(session);
    if (a == null || !a.active()) throw new BusinessException("Please sign in.");
    return a;
  }

  boolean admin() {
    return current().role() == Role.ADMIN;
  }

  String workspace() {
    return state.workspace;
  }

  boolean demo() {
    return state.demo;
  }

  void setup(String user, String name, char[] password, String workspace, boolean demo) {
    if (!needsSetup()) throw new BusinessException("Setup already completed.");
    String id = userId(user);
    Account a = Security.create(id, required(name, "Name", 80), Role.ADMIN, password, true);
    Store next = state.copy();
    next.accounts.put(id, a);
    next.workspace = required(workspace, "Workspace", 80);
    next.demo = demo;
    if (demo) seed(next, id);
    audit(next, id, "Workspace created", demo ? "With demonstration data" : "Empty workspace");
    storage.save(next);
    state = next;
    session = id;
  }

  void login(String user, char[] password) {
    String id = user == null ? "" : user.trim().toLowerCase(Locale.ROOT);
    Account a = state.accounts.get(id);
    if (a == null || !a.active() || !Security.verify(a, password))
      throw new BusinessException("Invalid username or password.");
    session = id;
  }

  void logout() {
    session = null;
  }

  private void requireAdmin() {
    if (!admin()) throw new BusinessException("Administrator permission is required.");
  }

  private void change(String action, String detail, Consumer<Store> operation) {
    String actor = current().id();
    Store next = state.copy();
    operation.accept(next);
    audit(next, actor, action, detail);
    storage.save(next);
    state = next;
  }

  List<Product> products() {
    current();
    return new MapRepository<>(state.products).all();
  }

  List<Category> categories() {
    current();
    return new MapRepository<>(state.categories).all();
  }

  List<Supplier> suppliers() {
    current();
    return new MapRepository<>(state.suppliers).all();
  }

  List<Account> accounts() {
    requireAdmin();
    return new MapRepository<>(state.accounts).all();
  }

  List<Transaction> transactions() {
    current();
    return state.transactions.stream()
        .filter(t -> admin() || t.actor().equals(session))
        .sorted(Comparator.comparing(Transaction::date).reversed())
        .toList();
  }

  List<Audit> audits() {
    requireAdmin();
    return state.audit.stream().sorted(Comparator.comparing(Audit::date).reversed()).toList();
  }

  Product product(String id) {
    current();
    return new MapRepository<>(state.products)
        .find(id)
        .orElseThrow(() -> new BusinessException("Product not found."));
  }

  String categoryName(String id) {
    Category c = state.categories.get(id);
    return c == null ? "Unassigned" : c.name();
  }

  String supplierName(String id) {
    Supplier s = state.suppliers.get(id);
    return s == null ? "Unassigned" : s.name();
  }

  void saveCategory(String id, String name) {
    requireAdmin();
    String n = required(name, "Category name", 80);
    String key = id == null ? UUID.randomUUID().toString() : id;
    change(
        "Category saved",
        n,
        s -> {
          if (id != null && !s.categories.containsKey(id))
            throw new BusinessException("Category not found.");
          if (s.categories.values().stream()
              .anyMatch(c -> !c.id().equals(key) && c.name().equalsIgnoreCase(n)))
            throw new BusinessException("Category name already exists.");
          s.categories.put(key, new Category(key, n));
        });
  }

  void removeCategory(String id) {
    requireAdmin();
    change(
        "Category removed",
        categoryName(id),
        s -> {
          if (s.products.values().stream().anyMatch(p -> p.category().equals(id)))
            throw new BusinessException("Category is used by a product.");
          if (s.categories.remove(id) == null) throw new BusinessException("Category not found.");
        });
  }

  void saveSupplier(String id, String name, String email, String phone) {
    requireAdmin();
    String n = required(name, "Supplier name", 100),
        e = optional(email, 120),
        p = optional(phone, 40);
    if (!e.isEmpty() && !e.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
      throw new BusinessException("Enter a valid email address.");
    String key = id == null ? UUID.randomUUID().toString() : id;
    change(
        "Supplier saved",
        n,
        s -> {
          if (id != null && !s.suppliers.containsKey(id))
            throw new BusinessException("Supplier not found.");
          if (s.suppliers.values().stream()
              .anyMatch(x -> !x.id().equals(key) && x.name().equalsIgnoreCase(n)))
            throw new BusinessException("Supplier name already exists.");
          s.suppliers.put(key, new Supplier(key, n, e, p));
        });
  }

  void removeSupplier(String id) {
    requireAdmin();
    change(
        "Supplier removed",
        supplierName(id),
        s -> {
          if (s.products.values().stream().anyMatch(p -> p.supplier().equals(id))
              || s.transactions.stream()
                  .anyMatch(
                      t ->
                          t.type() == MovementType.PURCHASE
                              && (id.equals(t.supplierId())
                                  || t.supplierId() == null && t.party().equals(supplierName(id)))))
            throw new BusinessException("Supplier is used by inventory or purchase history.");
          if (s.suppliers.remove(id) == null) throw new BusinessException("Supplier not found.");
        });
  }

  void saveProduct(boolean create, Product p) {
    requireAdmin();
    String id = required(p.id(), "SKU", 32).toUpperCase(Locale.ROOT);
    if (!id.matches("[A-Z0-9][A-Z0-9._-]*"))
      throw new BusinessException(
          "SKU may contain letters, numbers, dots, underscores and hyphens.");
    String name = required(p.name(), "Product name", 100);
    if (p.cost() < 0 || p.price() < 0 || p.cost() > 100_000_000 || p.price() > 100_000_000)
      throw new BusinessException("Price must be between 0 and 1,000,000 EUR.");
    quantity(p.stock(), true);
    quantity(p.reorder(), true);
    change(
        create ? "Product created" : "Product updated",
        id + " " + name,
        s -> {
          Product old = s.products.get(id);
          if (create && old != null) throw new BusinessException("SKU already exists.");
          if (!create && old == null) throw new BusinessException("Product not found.");
          if (!s.categories.containsKey(p.category()) || !s.suppliers.containsKey(p.supplier()))
            throw new BusinessException("Choose an existing category and supplier.");
          int stock = create ? p.stock() : old.stock();
          if (!p.active() && stock != 0)
            throw new BusinessException("Adjust stock to zero before archiving a product.");
          s.products.put(
              id,
              new Product(
                  id,
                  name,
                  p.category(),
                  p.supplier(),
                  p.cost(),
                  p.price(),
                  stock,
                  p.reorder(),
                  p.active()));
          if (create && stock > 0)
            s.transactions.add(
                new Transaction(
                    nextId(s, "OP"),
                    MovementType.OPENING,
                    LocalDateTime.now(),
                    "Initial inventory",
                    current().id(),
                    List.of(new Line(id, name, stock, p.cost()))));
        });
  }

  void adjust(String id, int target, String reason) {
    requireAdmin();
    quantity(target, true);
    String why = required(reason, "Adjustment reason", 200);
    change(
        "Stock adjusted",
        id + ": " + why,
        s -> {
          Product p = existing(s, id);
          if (!p.active()) throw new BusinessException("Archived product cannot be adjusted.");
          int delta = target - p.stock();
          if (delta == 0) throw new BusinessException("No stock change requested.");
          s.products.put(id, p.withStock(target));
          s.transactions.add(
              new Transaction(
                  nextId(s, "AD"),
                  MovementType.ADJUSTMENT,
                  LocalDateTime.now(),
                  why,
                  current().id(),
                  List.of(new Line(id, p.name(), delta, p.cost()))));
        });
  }

  Transaction sale(Map<String, Integer> order, String payment) {
    current();
    if (!Set.of("Cash", "Card", "Bank transfer").contains(payment))
      throw new BusinessException("Select a payment method.");
    return movement(MovementType.SALE, order, payment, Map.of());
  }

  Transaction purchase(Map<String, Integer> order, String supplier) {
    return purchase(order, supplier, Map.of());
  }

  Transaction purchase(Map<String, Integer> order, String supplier, Map<String, Long> costs) {
    requireAdmin();
    if (!state.suppliers.containsKey(supplier)) throw new BusinessException("Choose a supplier.");
    return movement(MovementType.PURCHASE, order, supplier, Map.copyOf(costs));
  }

  private Transaction movement(
      MovementType type, Map<String, Integer> order, String party, Map<String, Long> costs) {
    if (order == null || order.isEmpty()) throw new BusinessException("Add at least one product.");
    Map<String, Integer> copy = new LinkedHashMap<>(order);
    Transaction[] result = new Transaction[1];
    change(
        type == MovementType.SALE ? "Sale completed" : "Purchase received",
        copy.size() + " product lines",
        s -> {
          List<Line> lines = new ArrayList<>();
          for (var entry : copy.entrySet()) {
            Product p = existing(s, entry.getKey());
            int q = entry.getValue() == null ? 0 : entry.getValue();
            quantity(q, false);
            if (!p.active()) throw new BusinessException("Archived product: " + p.name());
            if (type == MovementType.SALE && p.stock() < q)
              throw new BusinessException("Insufficient stock for " + p.name() + ".");
            if (type == MovementType.PURCHASE && !p.supplier().equals(party))
              throw new BusinessException("Product does not belong to the selected supplier.");
            int newStock = type == MovementType.SALE ? p.stock() - q : Math.addExact(p.stock(), q);
            quantity(newStock, true);
            s.products.put(p.id(), p.withStock(newStock));
            long price =
                type == MovementType.SALE ? p.price() : costs.getOrDefault(p.id(), p.cost());
            if (price < 0 || price > 100_000_000)
              throw new BusinessException("Unit cost must be between 0 and 1,000,000 EUR.");
            lines.add(new Line(p.id(), p.name(), q, price));
          }
          Transaction t =
              new Transaction(
                  nextId(s, type == MovementType.SALE ? "SL" : "PO"),
                  type,
                  LocalDateTime.now(),
                  type == MovementType.SALE ? party : s.suppliers.get(party).name(),
                  current().id(),
                  lines,
                  type == MovementType.PURCHASE ? party : null);
          t.total();
          s.transactions.add(t);
          result[0] = t;
        });
    return result[0];
  }

  void saveAccount(
      String user, String name, Role role, char[] password, boolean active, boolean create) {
    requireAdmin();
    String id = userId(user), n = required(name, "Name", 80);
    if (role == null) throw new BusinessException("Choose a role.");
    change(
        "User saved",
        id,
        s -> {
          Account old = s.accounts.get(id);
          if (create && old != null) throw new BusinessException("Username already exists.");
          if (!create && old == null) throw new BusinessException("User not found.");
          if (id.equals(session) && (!active || role != Role.ADMIN))
            throw new BusinessException("You cannot disable or demote your own account.");
          Account a =
              (create || password != null && password.length > 0)
                  ? Security.create(id, n, role, password, active)
                  : new Account(id, n, role, old.salt(), old.hash(), active);
          s.accounts.put(id, a);
          if (s.accounts.values().stream().noneMatch(x -> x.active() && x.role() == Role.ADMIN))
            throw new BusinessException("At least one administrator is required.");
        });
  }

  void changePassword(char[] old, char[] newer) {
    Account a = current();
    if (!Security.verify(a, old)) throw new BusinessException("Current password is incorrect.");
    Account updated = Security.create(a.id(), a.name(), a.role(), newer, a.active());
    change("Password changed", a.id(), s -> s.accounts.put(a.id(), updated));
  }

  void setWorkspace(String name) {
    requireAdmin();
    String n = required(name, "Workspace", 80);
    change("Workspace renamed", n, s -> s.workspace = n);
  }

  long stockValue() {
    return products().stream()
        .filter(Product::active)
        .mapToLong(p -> Math.multiplyExact(p.cost(), p.stock()))
        .reduce(0, Math::addExact);
  }

  List<Product> lowStock() {
    return products().stream()
        .filter(p -> p.active() && p.stock() <= p.reorder())
        .sorted(Comparator.comparingInt(Product::stock))
        .toList();
  }

  long revenue(LocalDate start, LocalDate end) {
    return transactions().stream()
        .filter(
            t ->
                t.type() == MovementType.SALE
                    && !t.date().toLocalDate().isBefore(start)
                    && !t.date().toLocalDate().isAfter(end))
        .mapToLong(Transaction::total)
        .reduce(0, Math::addExact);
  }

  static long cents(String text) {
    try {
      return new BigDecimal(text.trim())
          .setScale(2, RoundingMode.UNNECESSARY)
          .movePointRight(2)
          .longValueExact();
    } catch (Exception e) {
      throw new BusinessException("Enter a valid amount with up to two decimal places.");
    }
  }

  static int number(String text) {
    try {
      return Integer.parseInt(text.trim());
    } catch (Exception e) {
      throw new BusinessException("Enter a valid whole number.");
    }
  }

  static String money(long cents) {
    return String.format(Locale.GERMANY, "€ %,.2f", BigDecimal.valueOf(cents, 2));
  }

  static String decimal(long cents) {
    return BigDecimal.valueOf(cents, 2).toPlainString();
  }

  private static String required(String value, String label, int max) {
    String v = optional(value, max);
    if (v.isBlank()) throw new BusinessException(label + " is required.");
    return v;
  }

  private static String optional(String value, int max) {
    String v = value == null ? "" : value.trim();
    if (v.length() > max) throw new BusinessException("Text exceeds " + max + " characters.");
    return v;
  }

  private static String userId(String user) {
    String id = required(user, "Username", 32).toLowerCase(Locale.ROOT);
    if (!id.matches("[a-z0-9][a-z0-9._-]{2,31}"))
      throw new BusinessException(
          "Username must be 3 to 32 letters, numbers, dots, underscores or hyphens.");
    return id;
  }

  private static void quantity(int q, boolean zero) {
    if (q < (zero ? 0 : 1) || q > 1_000_000)
      throw new BusinessException("Quantity must be " + (zero ? "0" : "1") + " to 1,000,000.");
  }

  private static Product existing(Store s, String id) {
    Product p = s.products.get(id);
    if (p == null) throw new BusinessException("Product not found.");
    return p;
  }

  private static String nextId(Store s, String prefix) {
    return prefix + "-" + String.format(Locale.ROOT, "%06d", s.sequence++);
  }

  private static void audit(Store s, String actor, String action, String detail) {
    s.audit.add(
        new Audit(UUID.randomUUID().toString(), LocalDateTime.now(), actor, action, detail));
  }

  private static void seed(Store s, String actor) {
    String[] cats = {"Electronics", "Accessories", "Stationery", "Packaging"};
    String[] suppliers = {
      "Nordline Distribution", "Westport Supplies", "Paperworks Wholesale", "Rhein Packaging"
    };
    for (int i = 0; i < cats.length; i++) {
      String id = "C" + i;
      s.categories.put(id, new Category(id, cats[i]));
      String sid = "S" + i;
      s.suppliers.put(sid, new Supplier(sid, suppliers[i], "", ""));
    }
    Object[][] data = {
      {"EL-1001", "Wireless mouse M240", 0, 1450L, 2499L, 18, 10},
      {"EL-1002", "Mechanical keyboard K8", 0, 4800L, 7999L, 28, 8},
      {"AC-1003", "USB-C cable 2 m", 1, 420L, 999L, 54, 15},
      {"AC-1004", "Aluminium laptop stand", 1, 1700L, 2999L, 4, 10},
      {"EL-1005", "USB-C hub 7-port", 0, 2100L, 3499L, 0, 5},
      {"OF-1006", "A4 premium notebook", 2, 240L, 590L, 86, 20},
      {"OF-1007", "Document organiser", 2, 600L, 1250L, 32, 8},
      {"PK-1008", "Shipping carton medium", 3, 120L, 250L, 65, 20},
      {"PK-1009", "Packing tape 50 m", 3, 140L, 350L, 8, 12},
      {"AC-1010", "Laptop sleeve 14 inch", 1, 1100L, 2299L, 22, 5},
      {"OF-1011", "Black ink pen pack", 2, 250L, 650L, 48, 10},
      {"EL-1012", "HDMI adapter", 0, 600L, 1499L, 16, 6}
    };
    for (Object[] r : data) {
      int c = (int) r[2];
      Product p =
          new Product(
              (String) r[0],
              (String) r[1],
              "C" + c,
              "S" + c,
              (long) r[3],
              (long) r[4],
              (int) r[5],
              (int) r[6],
              true);
      s.products.put(p.id(), p);
      if (p.stock() > 0)
        s.transactions.add(
            new Transaction(
                nextId(s, "OP"),
                MovementType.OPENING,
                LocalDateTime.now().minusDays(8),
                "Demo opening inventory",
                actor,
                List.of(new Line(p.id(), p.name(), p.stock(), p.cost()))));
    }
    for (int days = 6; days >= 0; days--) {
      Product p = s.products.get("EL-1001");
      int q = days % 3 + 1;
      s.products.put(p.id(), p.withStock(p.stock() - q));
      s.transactions.add(
          new Transaction(
              nextId(s, "SL"),
              MovementType.SALE,
              LocalDateTime.now().minusDays(days),
              "Demo cash sale",
              actor,
              List.of(new Line(p.id(), p.name(), q, p.price()))));
    }
  }
}
