package smartstock;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;

final class SqliteStorage implements Storage {
  private static final System.Logger LOG = System.getLogger(SqliteStorage.class.getName());
  private static final List<String> SETTINGS = List.of("workspace", "demo", "sequence");
  private final Path path;
  private FileChannel channel;
  private FileLock lock;
  private Store previous;

  SqliteStorage(Path path, Path legacy) {
    this.path = path.toAbsolutePath();
    try {
      Files.createDirectories(this.path.getParent());
      channel =
          FileChannel.open(
              this.path.resolveSibling(this.path.getFileName() + ".lock"),
              StandardOpenOption.CREATE,
              StandardOpenOption.WRITE);
      lock = channel.tryLock();
      if (lock == null) throw new IOException("Workspace in use");
      initialize(legacy);
    } catch (Exception e) {
      close();
      if (e instanceof BusinessException error) throw error;
      throw failure(
          "Cannot open the SQLite workspace. Check folder permissions and close other SmartStock"
              + " windows.",
          e);
    }
  }

  Connection connect() throws SQLException {
    Connection db = DriverManager.getConnection("jdbc:sqlite:" + path.toUri().toASCIIString());
    try (Statement sql = db.createStatement()) {
      sql.execute("PRAGMA foreign_keys = ON");
      sql.execute("PRAGMA busy_timeout = 5000");
    } catch (SQLException e) {
      db.close();
      throw e;
    }
    return db;
  }

  private void initialize(Path legacy) throws SQLException, IOException {
    try (Connection db = connect();
        Statement sql = db.createStatement()) {
      sql.execute("PRAGMA journal_mode = WAL");
      int version;
      try (ResultSet result = sql.executeQuery("PRAGMA user_version")) {
        version = result.next() ? result.getInt(1) : -1;
      }
      if (version < 0 || version > 1)
        throw new SQLException("Unsupported schema version " + version);
      if (version == 0) {
        db.setAutoCommit(false);
        try (var stream = SqliteStorage.class.getResourceAsStream("/schema.sql")) {
          if (stream == null) throw new IOException("schema.sql missing");
          for (String statement :
              new String(stream.readAllBytes(), StandardCharsets.UTF_8).split(";")) {
            if (!statement.isBlank()) sql.execute(statement);
          }
          if (legacy != null && !Files.notExists(legacy)) {
            try (FileStorage old = new FileStorage(legacy)) {
              Store imported = old.load();
              write(db, new Store(), imported);
              assertEquivalent(imported, read(db));
            }
          }
          validate(db);
          sql.execute("PRAGMA user_version = 1");
          db.commit();
        } catch (Exception e) {
          db.rollback();
          throw e;
        }
      } else {
        validate(db);
      }
    }
  }

  @Override
  public synchronized Store load() {
    try (Connection db = connect()) {
      db.setAutoCommit(false);
      Store result = read(db);
      db.commit();
      previous = result.copy();
      return result;
    } catch (SQLException e) {
      throw failure("The SQLite workspace could not be read.", e);
    }
  }

  @Override
  public synchronized void save(Store data) {
    if (previous == null) throw new IllegalStateException("Load the workspace before saving");
    try (Connection db = connect()) {
      db.setAutoCommit(false);
      try {
        write(db, previous, data);
        db.commit();
      } catch (SQLException | RuntimeException e) {
        db.rollback();
        throw e;
      }
      previous = data.copy();
    } catch (SQLException e) {
      throw failure("The SQLite operation failed. No changes were committed.", e);
    }
  }

  private static Store read(Connection db) throws SQLException {
    Store result = new Store();
    query(
        db,
        "SELECT * FROM users ORDER BY rowid",
        r -> {
          var item =
              new Account(
                  r.getString(1),
                  r.getString(2),
                  Role.valueOf(r.getString(3)),
                  r.getString(4),
                  r.getString(5),
                  r.getBoolean(6));
          result.accounts.put(item.id(), item);
        });
    query(
        db,
        "SELECT * FROM categories ORDER BY rowid",
        r -> {
          var item = new Category(r.getString(1), r.getString(2));
          result.categories.put(item.id(), item);
        });
    query(
        db,
        "SELECT * FROM suppliers ORDER BY rowid",
        r -> {
          var item = new Supplier(r.getString(1), r.getString(2), r.getString(3), r.getString(4));
          result.suppliers.put(item.id(), item);
        });
    query(
        db,
        "SELECT * FROM products ORDER BY rowid",
        r -> {
          var item =
              new Product(
                  r.getString(1),
                  r.getString(2),
                  r.getString(3),
                  r.getString(4),
                  r.getLong(5),
                  r.getLong(6),
                  r.getInt(7),
                  r.getInt(8),
                  r.getBoolean(9));
          result.products.put(item.id(), item);
        });
    Map<String, List<Line>> lines = new LinkedHashMap<>();
    query(
        db,
        """
        SELECT document, product, name, quantity, unit_price, position FROM purchase_items
        UNION ALL SELECT document, product, name, quantity, unit_price, position FROM sale_items
        UNION ALL SELECT document, product, name, delta, unit_price, position FROM stock_movements
            WHERE kind IN ('OPENING','ADJUSTMENT')
        ORDER BY document, position
        """,
        r ->
            lines
                .computeIfAbsent(r.getString(1), key -> new ArrayList<>())
                .add(new Line(r.getString(2), r.getString(3), r.getInt(4), r.getLong(5))));
    query(
        db,
        """
        SELECT m.document, m.kind, m.occurred, m.party, m.actor, p.supplier
        FROM stock_movements m LEFT JOIN purchases p ON p.id=m.purchase
        WHERE m.position=0 ORDER BY m.rowid
        """,
        r ->
            result.transactions.add(
                new Transaction(
                    r.getString(1),
                    MovementType.valueOf(r.getString(2)),
                    LocalDateTime.parse(r.getString(3)),
                    r.getString(4),
                    r.getString(5),
                    lines.get(r.getString(1)),
                    r.getString(6))));
    query(
        db,
        "SELECT * FROM audit_logs ORDER BY rowid",
        r ->
            result.audit.add(
                new Audit(
                    r.getString(1),
                    LocalDateTime.parse(r.getString(2)),
                    r.getString(3),
                    r.getString(4),
                    r.getString(5))));
    query(
        db,
        "SELECT * FROM settings",
        r -> {
          switch (r.getString(1)) {
            case "workspace" -> result.workspace = r.getString(2);
            case "demo" -> result.demo = Boolean.parseBoolean(r.getString(2));
            case "sequence" -> result.sequence = Long.parseLong(r.getString(2));
            default -> {}
          }
        });
    return result;
  }

  private static void write(Connection db, Store before, Store data) throws SQLException {
    upsert(
        db,
        "users",
        "id name role salt hash active",
        before.accounts,
        data.accounts,
        a -> new Object[] {a.id(), a.name(), a.role().name(), a.salt(), a.hash(), a.active()});
    upsert(
        db,
        "categories",
        "id name",
        before.categories,
        data.categories,
        c -> new Object[] {c.id(), c.name()});
    upsert(
        db,
        "suppliers",
        "id name email phone",
        before.suppliers,
        data.suppliers,
        s -> new Object[] {s.id(), s.name(), s.email(), s.phone()});
    upsert(
        db,
        "products",
        "id name category supplier cost price stock reorder active",
        before.products,
        data.products,
        p ->
            new Object[] {
              p.id(),
              p.name(),
              p.category(),
              p.supplier(),
              p.cost(),
              p.price(),
              p.stock(),
              p.reorder(),
              p.active()
            });
    for (var entry : before.categories.keySet()) {
      if (!data.categories.containsKey(entry))
        execute(db, "DELETE FROM categories WHERE id=?", entry);
    }
    for (var entry : before.suppliers.keySet()) {
      if (!data.suppliers.containsKey(entry))
        execute(db, "DELETE FROM suppliers WHERE id=?", entry);
    }
    for (Transaction t :
        data.transactions.subList(before.transactions.size(), data.transactions.size())) {
      insertTransaction(db, t);
    }
    for (Audit a : data.audit.subList(before.audit.size(), data.audit.size())) {
      execute(
          db,
          "INSERT INTO audit_logs VALUES (?,?,?,?,?)",
          a.id(),
          a.date().toString(),
          a.actor(),
          a.action(),
          a.detail());
    }
    upsert(db, "settings", "key value", settings(before), settings(data), v -> v);
  }

  private static Map<String, Object[]> settings(Store store) {
    return Map.of(
        SETTINGS.get(0),
        new Object[] {"workspace", store.workspace},
        SETTINGS.get(1),
        new Object[] {"demo", Boolean.toString(store.demo)},
        SETTINGS.get(2),
        new Object[] {"sequence", Long.toString(store.sequence)});
  }

  private static void insertTransaction(Connection db, Transaction t) throws SQLException {
    String purchase = t.type() == MovementType.PURCHASE ? t.id() : null;
    String sale = t.type() == MovementType.SALE ? t.id() : null;
    String date = t.date().toString();
    if (purchase != null) {
      execute(
          db,
          "INSERT INTO purchases VALUES (?,?,?,?,?)",
          purchase,
          date,
          t.party(),
          t.actor(),
          t.supplierId());
    } else if (sale != null) {
      execute(db, "INSERT INTO sales VALUES (?,?,?,?)", sale, date, t.party(), t.actor());
    }
    int position = 0;
    for (Line line : t.lines()) {
      if (purchase != null || sale != null) {
        String table = purchase != null ? "purchase_items" : "sale_items";
        execute(
            db,
            "INSERT INTO " + table + " VALUES (?,?,?,?,?,?)",
            t.id(),
            position,
            line.productId(),
            line.productName(),
            line.quantity(),
            line.unitPrice());
      }
      execute(
          db,
          "INSERT INTO stock_movements VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
          t.id(),
          position++,
          t.type().name(),
          date,
          t.party(),
          t.actor(),
          line.productId(),
          line.productName(),
          sale == null ? line.quantity() : -line.quantity(),
          line.unitPrice(),
          purchase,
          sale);
    }
  }

  private static <T> void upsert(
      Connection db,
      String table,
      String fields,
      Map<String, T> before,
      Map<String, T> after,
      Function<T, Object[]> bind)
      throws SQLException {
    String[] columns = fields.split(" ");
    var update = new StringJoiner(",");
    for (int i = 1; i < columns.length; i++) update.add(columns[i] + "=excluded." + columns[i]);
    String marks = String.join(",", Collections.nCopies(columns.length, "?"));
    String sql =
        "INSERT INTO "
            + table
            + " VALUES ("
            + marks
            + ") ON CONFLICT("
            + columns[0]
            + ") DO UPDATE SET "
            + update;
    try (PreparedStatement statement = db.prepareStatement(sql)) {
      for (var entry : after.entrySet()) {
        if (Objects.deepEquals(before.get(entry.getKey()), entry.getValue())) continue;
        bind(statement, bind.apply(entry.getValue()));
        statement.addBatch();
      }
      statement.executeBatch();
    }
  }

  private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
    for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
  }

  private static void execute(Connection db, String sql, Object... args) throws SQLException {
    try (PreparedStatement statement = db.prepareStatement(sql)) {
      bind(statement, args);
      statement.executeUpdate();
    }
  }

  @FunctionalInterface
  private interface RowReader {
    void read(ResultSet row) throws SQLException;
  }

  private static void query(Connection db, String sql, RowReader reader) throws SQLException {
    try (Statement statement = db.createStatement();
        ResultSet rows = statement.executeQuery(sql)) {
      while (rows.next()) reader.read(rows);
    }
  }

  static void validate(Connection db) throws SQLException {
    query(
        db,
        "PRAGMA integrity_check",
        r -> {
          if (!"ok".equals(r.getString(1))) throw new SQLException("SQLite integrity check failed");
        });
    query(
        db,
        "PRAGMA foreign_key_check",
        r -> {
          throw new SQLException("Invalid foreign key");
        });
    query(
        db,
        """
        SELECT p.id FROM products p LEFT JOIN stock_movements m ON m.product=p.id
        GROUP BY p.id HAVING p.stock <> COALESCE(SUM(m.delta),0)
        """,
        r -> {
          throw new SQLException("Stock ledger does not reconcile");
        });
  }

  private static void assertEquivalent(Store old, Store migrated) throws SQLException {
    if (!old.accounts.equals(migrated.accounts)
        || !old.categories.equals(migrated.categories)
        || !old.suppliers.equals(migrated.suppliers)
        || !old.products.equals(migrated.products)
        || !old.audit.equals(migrated.audit)
        || !old.transactions.equals(migrated.transactions)
        || !old.workspace.equals(migrated.workspace)
        || old.demo != migrated.demo
        || old.sequence != migrated.sequence) {
      throw new SQLException("Imported workspace differs from the legacy records");
    }
  }

  private static BusinessException failure(String message, Exception e) {
    LOG.log(System.Logger.Level.ERROR, message, e);
    return new BusinessException(message);
  }

  @Override
  public synchronized void close() {
    try {
      if (channel != null) channel.close();
    } catch (IOException e) {
      LOG.log(System.Logger.Level.WARNING, "Workspace lock could not be closed", e);
    }
  }
}
