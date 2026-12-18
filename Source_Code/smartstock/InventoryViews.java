package smartstock;

import java.awt.BorderLayout;
import java.time.LocalDate;
import java.util.*;
import javax.swing.*;

final class InventoryViews {
  private final Window window;
  private final InventoryService service;

  InventoryViews(Window window) {
    this.window = window;
    this.service = window.service;
  }

  JPanel inventory() {
    var page = window.base("Inventory", "Review stock balances, valuation and movement history.");
    var products = service.products();
    var stock =
        window.table(
            new String[] {
              "SKU", "Product", "Stock", "Reorder", "Required", "Value (EUR)", "Status", "Category"
            },
            products.stream()
                .filter(Product::active)
                .map(
                    p ->
                        new Object[] {
                          p.id(),
                          p.name(),
                          p.stock(),
                          p.reorder(),
                          Math.max(0, p.reorder() - p.stock()),
                          java.math.BigDecimal.valueOf(p.cost() * p.stock(), 2),
                          Window.status(p),
                          service.categoryName(p.category())
                        })
                .toArray(Object[][]::new));
    var movements =
        window.table(
            new String[] {"Reference", "Date", "Type", "SKU", "Change", "User"},
            service.transactions().stream()
                .flatMap(
                    t ->
                        t.lines().stream()
                            .map(
                                l ->
                                    new Object[] {
                                      t.id(),
                                      window.dateFmt.format(t.date()),
                                      t.type(),
                                      l.productId(),
                                      t.type() == MovementType.SALE ? -l.quantity() : l.quantity(),
                                      t.actor()
                                    }))
                .toArray(Object[][]::new));
    var search = Window.field("");
    var status = new JComboBox<>(new String[] {"All", "In stock", "Low stock", "Out of stock"});
    var categories =
        new JComboBox<>(
            java.util.stream.Stream.concat(
                    java.util.stream.Stream.of("All"),
                    service.categories().stream().map(Category::name))
                .toArray(String[]::new));
    Window.filter(stock, search, status, 6, categories, 7);
    var tabs = new JTabbedPane();
    tabs.addTab(
        "Stock balances",
        window.tableBody(
            Window.row(
                Window.label("Search", 12, true, Window.MUTED),
                search,
                status,
                categories,
                Window.button(
                    "Export CSV", false, () -> window.exportTable(stock, "inventory.csv"))),
            stock));
    tabs.addTab(
        "Stock movements",
        window.tableBody(
            Window.row(
                Window.button(
                    "Export CSV",
                    false,
                    () -> window.exportTable(movements, "stock-movements.csv"))),
            movements));
    page.add(tabs, BorderLayout.CENTER);
    return page;
  }

  void categoryProducts(Category category) {
    var table =
        window.table(
            new String[] {"SKU", "Product", "Stock", "Status"},
            service.products().stream()
                .filter(p -> p.category().equals(category.id()))
                .map(p -> new Object[] {p.id(), p.name(), p.stock(), Window.status(p)})
                .toArray(Object[][]::new));
    showTable(category.name(), table, "category-products.csv");
  }

  void productDetails(Product p) {
    var fields = Window.stack();
    Window.addForm(fields, 0, "SKU", Window.label(p.id(), 14, false, Window.INK));
    Window.addForm(
        fields,
        2,
        "Category",
        Window.label(service.categoryName(p.category()), 14, false, Window.INK));
    Window.addForm(
        fields,
        4,
        "Supplier",
        Window.label(service.supplierName(p.supplier()), 14, false, Window.INK));
    Window.addForm(
        fields,
        6,
        "Available stock",
        Window.label(Integer.toString(p.stock()), 14, false, Window.INK));
    Window.addForm(fields, 8, "Status", Window.label(Window.status(p), 14, false, Window.INK));
    JOptionPane.showMessageDialog(window, fields, p.name(), JOptionPane.PLAIN_MESSAGE);
  }

  void performance(LocalDate start, LocalDate end) {
    var sales =
        service.transactions().stream()
            .filter(
                t ->
                    t.type() == MovementType.SALE
                        && !t.date().toLocalDate().isBefore(start)
                        && !t.date().toLocalDate().isAfter(end))
            .toList();
    Map<String, Long> revenue = new LinkedHashMap<>();
    Map<String, Long> quantities = new LinkedHashMap<>();
    for (Transaction sale : sales) {
      for (Line line : sale.lines()) {
        revenue.merge(line.productId(), line.total(), Math::addExact);
        quantities.merge(line.productId(), (long) line.quantity(), Math::addExact);
      }
    }
    var rows =
        revenue.keySet().stream()
            .map(
                sku ->
                    new Object[] {
                      sku,
                      service.product(sku).name(),
                      quantities.get(sku),
                      InventoryService.decimal(revenue.get(sku))
                    })
            .toArray(Object[][]::new);
    var table = window.table(new String[] {"SKU", "Product", "Units sold", "Revenue (EUR)"}, rows);
    showTable("Product performance", table, "product-performance.csv");
  }

  private void showTable(String title, JTable table, String filename) {
    var dialog = new JDialog(window, title, true);
    var body =
        window.tableBody(
            Window.row(
                Window.button("Export CSV", true, () -> window.exportTable(table, filename)),
                Window.button("Close", false, dialog::dispose)),
            table);
    Window.pad(body, 16, 16, 16, 16);
    dialog.setContentPane(body);
    dialog.setSize(700, 440);
    dialog.setLocationRelativeTo(window);
    dialog.setVisible(true);
  }
}
