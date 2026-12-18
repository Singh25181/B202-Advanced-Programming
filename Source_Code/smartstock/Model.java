package smartstock;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.*;

interface Identified {
  String id();
}

interface Repository<T extends Identified> {
  List<T> all();

  Optional<T> find(String id);
}

record Category(String id, String name) implements Identified, Serializable {}

record Supplier(String id, String name, String email, String phone)
    implements Identified, Serializable {}

record Product(
    String id,
    String name,
    String category,
    String supplier,
    long cost,
    long price,
    int stock,
    int reorder,
    boolean active)
    implements Identified, Serializable {
  Product withStock(int quantity) {
    return new Product(id, name, category, supplier, cost, price, quantity, reorder, active);
  }
}

enum Role {
  ADMIN,
  STAFF
}

record Account(String id, String name, Role role, String salt, String hash, boolean active)
    implements Identified, Serializable {}

record Line(String productId, String productName, int quantity, long unitPrice)
    implements Serializable {
  long total() {
    return Math.multiplyExact(unitPrice, quantity);
  }
}

enum MovementType {
  SALE,
  PURCHASE,
  OPENING,
  ADJUSTMENT
}

record Transaction(
    String id,
    MovementType type,
    LocalDateTime date,
    String party,
    String actor,
    List<Line> lines,
    String supplierId)
    implements Identified, Serializable {
  Transaction(
      String id,
      MovementType type,
      LocalDateTime date,
      String party,
      String actor,
      List<Line> lines) {
    this(id, type, date, party, actor, lines, null);
  }

  Transaction {
    lines = List.copyOf(lines);
  }

  long total() {
    return lines.stream().mapToLong(Line::total).reduce(0, Math::addExact);
  }

  int units() {
    return lines.stream().mapToInt(Line::quantity).sum();
  }
}

record Audit(String id, LocalDateTime date, String actor, String action, String detail)
    implements Identified, Serializable {}

class Store implements Serializable {
  private static final long serialVersionUID = 1L;
  final LinkedHashMap<String, Category> categories = new LinkedHashMap<>();
  final LinkedHashMap<String, Supplier> suppliers = new LinkedHashMap<>();
  final LinkedHashMap<String, Product> products = new LinkedHashMap<>();
  final LinkedHashMap<String, Account> accounts = new LinkedHashMap<>();
  final ArrayList<Transaction> transactions = new ArrayList<>();
  final ArrayList<Audit> audit = new ArrayList<>();
  String workspace = "Main warehouse";
  boolean demo = false;
  long sequence = 1;

  Store copy() {
    Store s = new Store();
    s.categories.putAll(categories);
    s.suppliers.putAll(suppliers);
    s.products.putAll(products);
    s.accounts.putAll(accounts);
    s.transactions.addAll(transactions);
    s.audit.addAll(audit);
    s.workspace = workspace;
    s.demo = demo;
    s.sequence = sequence;
    return s;
  }
}

final class MapRepository<T extends Identified> implements Repository<T> {
  private final Map<String, T> data;

  MapRepository(Map<String, T> data) {
    this.data = data;
  }

  public List<T> all() {
    return List.copyOf(data.values());
  }

  public Optional<T> find(String id) {
    return Optional.ofNullable(data.get(id));
  }
}

class BusinessException extends RuntimeException {
  BusinessException(String message) {
    super(message);
  }
}
