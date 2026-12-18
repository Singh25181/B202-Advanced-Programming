package smartstock;

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.function.*;
import java.util.stream.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import javax.swing.table.*;

public final class Main {
  static Path workspaceDirectory() {
    Path defaultFolder =
        Path.of(
            System.getenv().getOrDefault("LOCALAPPDATA", System.getProperty("user.home")),
            "SmartStock");
    return Path.of(System.getProperty("smartstock.data", defaultFolder.toString()));
  }

  public static void main(String[] args) {
    SwingUtilities.invokeLater(
        () -> {
          try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            Path folder = workspaceDirectory();
            SqliteStorage storage =
                new SqliteStorage(
                    folder.resolve("workspace.sqlite"), folder.resolve("workspace.dat"));
            InventoryService service = new InventoryService(storage);
            Window w = new Window(service, storage);
            w.setVisible(true);
          } catch (Exception e) {
            JOptionPane.showMessageDialog(
                null, e.getMessage(), "SmartStock", JOptionPane.ERROR_MESSAGE);
          }
        });
  }
}

final class Window extends JFrame {
  static final Color WHITE = Color.WHITE,
      INK = new Color(36, 39, 44),
      MUTED = new Color(100, 107, 117),
      BLUE = new Color(41, 77, 134),
      PALE = new Color(240, 243, 248),
      BORDER = new Color(220, 224, 230),
      GREEN = new Color(40, 122, 75),
      AMBER = new Color(132, 83, 17),
      PLUM = new Color(103, 80, 164),
      NAV = new Color(240, 241, 243);
  final InventoryService service;
  final Storage storage;
  final JPanel content = new JPanel(new BorderLayout());
  final JPanel nav = new JPanel();
  final JLabel workspace = new JLabel();
  final JLabel person = new JLabel();
  final Map<String, JButton> links = new LinkedHashMap<>();
  String page = "Overview";
  final DateTimeFormatter dateFmt =
      DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.ENGLISH);
  final LinkedHashMap<String, Integer> cart = new LinkedHashMap<>();
  String cartMode = "";

  Window(InventoryService service, Storage storage) {
    super("SmartStock");
    this.service = service;
    this.storage = storage;
    setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
    setMinimumSize(new Dimension(950, 650));
    Rectangle work = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    setSize(Math.min(1320, work.width), Math.min(820, work.height));
    setLocationRelativeTo(null);
    addWindowListener(
        new WindowAdapter() {
          public void windowClosing(WindowEvent e) {
            if (confirm("Close SmartStock?")) {
              storage.close();
              dispose();
              System.exit(0);
            }
          }
        });
    fontDefaults();
    loginScreen();
  }

  static void fontDefaults() {
    Font f = new Font("Segoe UI", Font.PLAIN, 14);
    for (Object key : Collections.list(UIManager.getDefaults().keys()))
      if (UIManager.get(key) instanceof Font) UIManager.put(key, f);
  }

  static JPanel panel(LayoutManager layout, Color bg) {
    JPanel p = new JPanel(layout);
    p.setBackground(bg);
    return p;
  }

  static JLabel label(String text, int size, boolean bold, Color color) {
    JLabel l = new JLabel(text);
    l.setForeground(color);
    l.setFont(new Font("Segoe UI", bold ? Font.BOLD : Font.PLAIN, size));
    return l;
  }

  static void pad(JComponent c, int t, int l, int b, int r) {
    c.setBorder(new EmptyBorder(t, l, b, r));
  }

  static JButton button(String text, boolean primary, Runnable action) {
    JButton b = new StockButton(text, primary, false);
    b.addActionListener(e -> action.run());
    return b;
  }

  static JPanel row(Component... children) {
    JPanel p = panel(new FlowLayout(FlowLayout.LEFT, 8, 0), WHITE);
    for (Component c : children) p.add(c);
    return p;
  }

  static JPanel stack() {
    JPanel p = panel(new GridBagLayout(), WHITE);
    return p;
  }

  static void addForm(JPanel p, int y, String title, JComponent field) {
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.gridy = y;
    c.weightx = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.anchor = GridBagConstraints.WEST;
    c.insets = new Insets(3, 0, 3, 0);
    JLabel caption = label(title, 13, true, INK);
    caption.setLabelFor(field);
    p.add(caption, c);
    c.gridy = y + 1;
    c.insets = new Insets(0, 0, 4, 0);
    p.add(field, c);
  }

  static JTextField field(String value) {
    JTextField t = new JTextField(value, 22);
    t.setMargin(new Insets(7, 8, 7, 8));
    return t;
  }

  static JPasswordField password() {
    JPasswordField p = new JPasswordField(22);
    p.setMargin(new Insets(7, 8, 7, 8));
    return p;
  }

  static JCheckBox check(String title, boolean value) {
    JCheckBox c = new JCheckBox(title, value);
    c.setBackground(WHITE);
    return c;
  }

  void guard(Runnable r) {
    try {
      r.run();
    } catch (BusinessException | ArithmeticException e) {
      JOptionPane.showMessageDialog(
          this, e.getMessage(), "Check the details", JOptionPane.WARNING_MESSAGE);
    } catch (Exception e) {
      JOptionPane.showMessageDialog(
          this,
          "The operation could not be completed. " + e.getMessage(),
          "SmartStock",
          JOptionPane.ERROR_MESSAGE);
    }
  }

  boolean confirm(String s) {
    return JOptionPane.showConfirmDialog(this, s, "SmartStock", JOptionPane.YES_NO_OPTION)
        == JOptionPane.YES_OPTION;
  }

  void info(String text) {
    JOptionPane.showMessageDialog(this, text, "SmartStock", JOptionPane.INFORMATION_MESSAGE);
  }

  void loginScreen() {
    JPanel outer = panel(new GridBagLayout(), PALE), form = stack();
    pad(form, 28, 36, 30, 36);
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.gridy = 0;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.weightx = 1;
    c.insets = new Insets(0, 0, 8, 0);
    form.add(label("smartstock.", 32, true, BLUE), c);
    c.gridy++;
    form.add(
        label(
            service.needsSetup() ? "Create your workspace" : "Sign in to your workspace",
            18,
            true,
            INK),
        c);
    c.gridy++;
    form.add(
        label(
            service.needsSetup()
                ? "Set up the administrator account."
                : "Use your account to continue.",
            13,
            false,
            MUTED),
        c);
    JTextField user = field(""), name = field(""), ws = field("Main warehouse");
    JPasswordField pass = password(), repeat = password();
    JCheckBox demo = check("Include demonstration inventory", true);
    addForm(form, 3, "Username", user);
    if (service.needsSetup()) {
      addForm(form, 5, "Full name", name);
      addForm(form, 7, "Workspace name", ws);
      addForm(form, 9, "Password (at least 8 characters)", pass);
      addForm(form, 11, "Confirm password", repeat);
      c.gridy = 13;
      form.add(demo, c);
    } else addForm(form, 5, "Password", pass);
    JButton enter =
        button(
            service.needsSetup() ? "Create workspace" : "Sign in",
            true,
            () ->
                guard(
                    () -> {
                      char[] a = pass.getPassword(), b = repeat.getPassword();
                      try {
                        if (service.needsSetup()) {
                          if (!Arrays.equals(a, b))
                            throw new BusinessException("Passwords do not match.");
                          service.setup(
                              user.getText(), name.getText(), a, ws.getText(), demo.isSelected());
                        } else service.login(user.getText(), a);
                        shell();
                      } finally {
                        Arrays.fill(a, '\0');
                        Arrays.fill(b, '\0');
                        pass.setText("");
                        repeat.setText("");
                      }
                    }));
    c.gridy = 14;
    c.insets = new Insets(8, 0, 0, 0);
    form.add(enter, c);
    outer.add(form);
    setContentPane(outer);
    getRootPane().setDefaultButton(enter);
    revalidate();
    repaint();
  }

  void shell() {
    getRootPane().setDefaultButton(null);
    JPanel root = panel(new BorderLayout(), WHITE), top = panel(new BorderLayout(), WHITE);
    pad(top, 13, 22, 13, 22);
    top.add(label("smartstock.", 25, true, BLUE), BorderLayout.WEST);
    JPanel right =
        row(
            workspace,
            person,
            button(
                "Sign out",
                false,
                () -> {
                  if (confirm("Sign out of this workspace?")) {
                    service.logout();
                    clearCart();
                    loginScreen();
                  }
                }));
    top.add(right, BorderLayout.EAST);
    root.add(top, BorderLayout.NORTH);
    nav.removeAll();
    nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
    nav.setBackground(NAV);
    nav.setPreferredSize(new Dimension(200, 0));
    pad(nav, 10, 11, 10, 11);
    links.clear();
    group("WORKSPACE", "Overview", "Products", "Inventory", "Categories", "Suppliers");
    group("TRANSACTIONS", "Purchases", "Sales");
    if (service.admin()) group("MANAGEMENT", "Reports", "Activity history", "Users", "Settings");
    else group("ACCOUNT", "Reports", "Settings");
    nav.add(Box.createVerticalGlue());
    root.add(nav, BorderLayout.WEST);
    root.add(content, BorderLayout.CENTER);
    setContentPane(root);
    page = "Overview";
    showPage(page);
    revalidate();
    repaint();
  }

  void group(String title, String... names) {
    JLabel l = label(title, 10, true, MUTED);
    l.setAlignmentX(LEFT_ALIGNMENT);
    pad(l, 9, 12, 5, 0);
    nav.add(l);
    for (String n : names) {
      if (n.equals("Purchases") && !service.admin()) continue;
      JButton b = new StockButton(n, false, true);
      b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 35));
      b.setAlignmentX(LEFT_ALIGNMENT);
      b.setHorizontalAlignment(SwingConstants.LEFT);
      b.addActionListener(e -> guard(() -> showPage(n)));
      links.put(n, b);
      nav.add(b);
      nav.add(Box.createVerticalStrut(2));
    }
  }

  void showPage(String target) {
    if (!target.equals(page)
        && !cart.isEmpty()
        && ((page.equals("Sales") || page.equals("Purchases")))) {
      if (!confirm("Discard the current transaction draft?")) return;
      clearCart();
      cartMode = "";
    }
    page = target;
    workspace.setText(service.workspace() + (service.demo() ? " (Demo)" : ""));
    person.setText(
        service.current().name() + " · " + (service.admin() ? "Administrator" : "Staff"));
    for (var e : links.entrySet()) {
      boolean selected = e.getKey().equals(page);
      e.getValue().setSelected(selected);
      e.getValue().setFont(new Font("Segoe UI", selected ? Font.BOLD : Font.PLAIN, 14));
    }
    content.removeAll();
    JPanel view =
        switch (page) {
          case "Overview" -> overview();
          case "Products" -> products();
          case "Inventory" -> new InventoryViews(this).inventory();
          case "Categories" -> categories();
          case "Suppliers" -> suppliers();
          case "Sales" -> transactions(false);
          case "Purchases" -> transactions(true);
          case "Reports" -> reports();
          case "Activity history" -> activity();
          case "Users" -> users();
          case "Settings" -> settings();
          default -> overview();
        };
    content.add(view, BorderLayout.CENTER);
    content.revalidate();
    content.repaint();
  }

  JPanel base(String title, String subtitle, JComponent... actions) {
    JPanel p = panel(new BorderLayout(0, 19), WHITE);
    pad(p, 22, 27, 20, 27);
    JPanel header = panel(new BorderLayout(), WHITE),
        text = panel(new GridLayout(2, 1, 0, 4), WHITE);
    text.add(label(title, 27, true, INK));
    text.add(label(subtitle, 13, false, MUTED));
    header.add(text, BorderLayout.CENTER);
    header.add(row(actions), BorderLayout.EAST);
    p.add(header, BorderLayout.NORTH);
    return p;
  }

  JTable table(String[] headers, Object[][] data) {
    DefaultTableModel model =
        new DefaultTableModel(data, headers) {
          public boolean isCellEditable(int r, int c) {
            return false;
          }

          public Class<?> getColumnClass(int c) {
            for (int i = 0; i < getRowCount(); i++) {
              Object o = getValueAt(i, c);
              if (o != null) return o.getClass();
            }
            return Object.class;
          }
        };
    JTable t =
        new JTable(model) {
          @Override
          public String getToolTipText(MouseEvent event) {
            int row = rowAtPoint(event.getPoint()), column = columnAtPoint(event.getPoint());
            if (row < 0 || column < 0) return null;
            return Objects.toString(getValueAt(row, column), "");
          }
        };
    t.setRowHeight(33);
    t.setShowGrid(false);
    t.setIntercellSpacing(new Dimension(0, 0));
    t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    t.setSelectionBackground(new Color(221, 232, 249));
    t.setSelectionForeground(INK);
    t.setForeground(INK);
    t.setFillsViewportHeight(true);
    t.setAutoCreateRowSorter(true);
    t.getTableHeader().setReorderingAllowed(false);
    t.getTableHeader().setBackground(PALE);
    t.getTableHeader().setForeground(MUTED);
    t.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
    t.getTableHeader().setPreferredSize(new Dimension(0, 36));
    DefaultTableCellRenderer renderer =
        new DefaultTableCellRenderer() {
          public Component getTableCellRendererComponent(
              JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            setBorder(new EmptyBorder(0, 9, 0, 9));
            if (!selected) {
              setBackground(row % 2 == 0 ? WHITE : new Color(248, 249, 251));
              setForeground(
                  "Low stock".equals(value) || "Out of stock".equals(value)
                      ? AMBER
                      : "In stock".equals(value) ? GREEN : INK);
            }
            setHorizontalAlignment(
                value instanceof Number || value instanceof String s && s.startsWith("€")
                    ? RIGHT
                    : LEFT);
            return this;
          }
        };
    t.setDefaultRenderer(Object.class, renderer);
    t.setDefaultRenderer(Integer.class, renderer);
    t.setDefaultRenderer(Long.class, renderer);
    return t;
  }

  private static void widths(JTable table, int... widths) {
    for (int i = 0; i < widths.length; i++)
      table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
  }

  static JScrollPane scroll(JComponent c) {
    JScrollPane s = new JScrollPane(c);
    s.setBorder(new LineBorder(BORDER));
    s.getViewport().setBackground(WHITE);
    return s;
  }

  static int selected(JTable t) {
    int i = t.getSelectedRow();
    if (i < 0) throw new BusinessException("Select a record first.");
    return t.convertRowIndexToModel(i);
  }

  static void filter(JTable t, JTextField search, JComboBox<String> categories, int column) {
    filter(t, search, categories, column, null, 0);
  }

  static void filter(
      JTable t,
      JTextField search,
      JComboBox<String> categories,
      int column,
      JComboBox<String> extra,
      int extraColumn) {
    TableRowSorter<TableModel> sorter = new TableRowSorter<>(t.getModel());
    t.setRowSorter(sorter);
    Runnable r =
        () -> {
          String q = search.getText().trim().toLowerCase(Locale.ROOT);
          String c = categories == null ? "All" : String.valueOf(categories.getSelectedItem());
          sorter.setRowFilter(
              new RowFilter<TableModel, Integer>() {
                public boolean include(Entry<? extends TableModel, ? extends Integer> e) {
                  boolean text = false;
                  for (int i = 0; i < e.getValueCount(); i++)
                    if (e.getStringValue(i).toLowerCase(Locale.ROOT).contains(q)) text = true;
                  String second = extra == null ? "All" : String.valueOf(extra.getSelectedItem());
                  return text
                      && (c.equals("All") || e.getStringValue(column).equals(c))
                      && (second.equals("All") || e.getStringValue(extraColumn).equals(second));
                }
              });
        };
    search
        .getDocument()
        .addDocumentListener(
            new DocumentListener() {
              public void insertUpdate(DocumentEvent e) {
                r.run();
              }

              public void removeUpdate(DocumentEvent e) {
                r.run();
              }

              public void changedUpdate(DocumentEvent e) {
                r.run();
              }
            });
    if (categories != null) categories.addActionListener(e -> r.run());
    if (extra != null) extra.addActionListener(e -> r.run());
  }

  JPanel overview() {
    JPanel p =
        base(
            "Overview",
            "Inventory operations and business performance.",
            button("New sale", true, () -> showPage("Sales")));
    JPanel body = panel(new BorderLayout(0, 20), WHITE);
    JPanel metrics = panel(new GridLayout(1, 4, 10, 0), WHITE);
    long active = service.products().stream().filter(Product::active).count();
    metrics.add(
        metric(
            "Active products",
            Long.toString(active),
            "Catalogue records",
            BLUE,
            new Color(234, 240, 250)));
    metrics.add(
        metric(
            "Inventory value",
            InventoryService.money(service.stockValue()),
            "At purchase cost",
            PLUM,
            new Color(242, 237, 249)));
    metrics.add(
        metric(
            "Today's revenue",
            InventoryService.money(service.revenue(LocalDate.now(), LocalDate.now())),
            "Recorded sales",
            GREEN,
            new Color(234, 245, 238)));
    metrics.add(
        metric(
            "Reorder required",
            Integer.toString(service.lowStock().size()),
            "At reorder threshold",
            AMBER,
            new Color(252, 244, 225)));
    body.add(metrics, BorderLayout.NORTH);
    JPanel center = panel(new GridLayout(1, 2, 22, 0), WHITE),
        chart = panel(new BorderLayout(0, 10), WHITE);
    chart.add(label("Sales activity, last 7 days", 16, true, INK), BorderLayout.NORTH);
    chart.add(new RevenueChart(service), BorderLayout.CENTER);
    center.add(chart);
    JPanel stock = panel(new BorderLayout(0, 10), WHITE);
    stock.add(label("Stock availability", 16, true, INK), BorderLayout.NORTH);
    Object[][] counts = {
      {
        "Available",
        service.products().stream().filter(x -> x.active() && x.stock() > x.reorder()).count()
      },
      {
        "Below reorder level",
        service.products().stream()
            .filter(x -> x.active() && x.stock() > 0 && x.stock() <= x.reorder())
            .count()
      },
      {
        "Out of stock",
        service.products().stream().filter(x -> x.active() && x.stock() == 0).count()
      },
      {
        "Total units",
        service.products().stream().filter(Product::active).mapToLong(Product::stock).sum()
      }
    };
    stock.add(scroll(table(new String[] {"Status", "Count"}, counts)), BorderLayout.CENTER);
    center.add(stock);
    body.add(center, BorderLayout.CENTER);
    JPanel low = panel(new BorderLayout(0, 9), WHITE);
    low.add(label("Replenishment queue", 16, true, INK), BorderLayout.NORTH);
    JTable t =
        table(
            new String[] {"SKU", "Product", "Available", "Reorder level", "Status"},
            service.lowStock().stream()
                .map(x -> new Object[] {x.id(), x.name(), x.stock(), x.reorder(), status(x)})
                .toArray(Object[][]::new));
    JScrollPane sp = scroll(t);
    sp.setPreferredSize(new Dimension(0, 155));
    low.add(sp, BorderLayout.CENTER);
    JPanel recent = panel(new BorderLayout(0, 9), WHITE);
    recent.add(label("Recent transactions", 16, true, INK), BorderLayout.NORTH);
    JScrollPane recentScroll =
        scroll(
            table(
                new String[] {"Reference", "Type", "Date"},
                service.transactions().stream()
                    .limit(5)
                    .map(x -> new Object[] {x.id(), x.type(), dateFmt.format(x.date())})
                    .toArray(Object[][]::new)));
    recentScroll.setPreferredSize(new Dimension(0, 155));
    recent.add(recentScroll, BorderLayout.CENTER);
    JPanel lower = panel(new GridLayout(1, 2, 18, 0), WHITE);
    lower.add(low);
    lower.add(recent);
    body.add(lower, BorderLayout.SOUTH);
    p.add(body);
    return p;
  }

  JPanel metric(String title, String value, String desc, Color color, Color bg) {
    JPanel p = panel(new GridLayout(3, 1, 0, 6), bg);
    pad(p, 13, 15, 13, 15);
    p.add(label(title, 12, true, color));
    p.add(label(value, 24, true, INK));
    p.add(label(desc, 11, false, MUTED));
    return p;
  }

  static String status(Product p) {
    return !p.active()
        ? "Archived"
        : p.stock() == 0 ? "Out of stock" : p.stock() <= p.reorder() ? "Low stock" : "In stock";
  }

  JPanel products() {
    List<Product> list = service.products();
    JTable t =
        table(
            new String[] {
              "SKU",
              "Product",
              "Category",
              "Supplier",
              "Cost",
              "Price",
              "Stock",
              "Reorder",
              "Status"
            },
            list.stream()
                .map(
                    x ->
                        new Object[] {
                          x.id(),
                          x.name(),
                          service.categoryName(x.category()),
                          service.supplierName(x.supplier()),
                          InventoryService.money(x.cost()),
                          InventoryService.money(x.price()),
                          x.stock(),
                          x.reorder(),
                          status(x)
                        })
                .toArray(Object[][]::new));
    widths(t, 90, 190, 100, 155, 75, 75, 58, 65, 86);
    JPanel p =
        base(
            "Products",
            "Manage product records, stock and pricing.",
            service.admin()
                ? row(
                    button("Export CSV", false, () -> exportTable(t, "products.csv")),
                    button("Add product", true, () -> editProduct(null)))
                : button("Export CSV", false, () -> exportTable(t, "products.csv")));
    JTextField q = field("");
    q.setToolTipText("Search products");
    JComboBox<String> cat =
        new JComboBox<>(
            Stream.concat(Stream.of("All"), service.categories().stream().map(Category::name))
                .toArray(String[]::new));
    q.setColumns(14);
    JComboBox<String> stock =
        new JComboBox<>(new String[] {"All", "In stock", "Low stock", "Out of stock", "Archived"});
    filter(t, q, cat, 2, stock, 8);
    JPanel toolbar =
        row(
            label("Search", 12, true, MUTED),
            q,
            label("Category", 12, true, MUTED),
            cat,
            label("Stock", 12, true, MUTED),
            stock);
    toolbar.add(
        button(
            "View",
            false,
            () -> guard(() -> new InventoryViews(this).productDetails(list.get(selected(t))))));
    if (service.admin()) {
      toolbar.add(button("Edit", false, () -> guard(() -> editProduct(list.get(selected(t))))));
      toolbar.add(button("Adjust stock", false, () -> guard(() -> adjust(list.get(selected(t))))));
    }
    p.add(tableBody(toolbar, t));
    return p;
  }

  JPanel tableBody(JPanel toolbar, JTable t) {
    JPanel b = panel(new BorderLayout(0, 12), WHITE);
    b.add(toolbar, BorderLayout.NORTH);
    b.add(scroll(t), BorderLayout.CENTER);
    return b;
  }

  record Choice(String id, String name) {
    public String toString() {
      return name;
    }
  }

  JComboBox<Choice> choices(List<Choice> options, String selected) {
    JComboBox<Choice> c = new JComboBox<>(options.toArray(Choice[]::new));
    for (int i = 0; i < c.getItemCount(); i++)
      if (c.getItemAt(i).id().equals(selected)) c.setSelectedIndex(i);
    return c;
  }

  String choice(JComboBox<Choice> c) {
    Choice x = (Choice) c.getSelectedItem();
    if (x == null) throw new BusinessException("Choose a record.");
    return x.id();
  }

  boolean formDialog(String title, JPanel form, Runnable save) {
    JDialog d = new JDialog(this, title, true);
    d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
    JPanel shell = panel(new BorderLayout(0, 12), WHITE);
    pad(shell, 18, 25, 18, 25);
    shell.add(form, BorderLayout.CENTER);
    boolean[] ok = {false};
    JButton submit =
        button(
            "Save",
            true,
            () -> {
              try {
                save.run();
                ok[0] = true;
                d.dispose();
              } catch (Exception e) {
                JOptionPane.showMessageDialog(
                    d, e.getMessage(), "Check the details", JOptionPane.WARNING_MESSAGE);
              }
            });
    JPanel actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), WHITE);
    actions.add(button("Cancel", false, d::dispose));
    actions.add(submit);
    shell.add(actions, BorderLayout.SOUTH);
    d.setContentPane(shell);
    d.getRootPane().setDefaultButton(submit);
    d.pack();
    d.setMinimumSize(new Dimension(400, d.getHeight()));
    d.setLocationRelativeTo(this);
    d.setVisible(true);
    return ok[0];
  }

  void editProduct(Product old) {
    guard(
        () -> {
          if (service.categories().isEmpty() || service.suppliers().isEmpty())
            throw new BusinessException("Create a category and a supplier first.");
          JPanel f = stack();
          JTextField sku = field(old == null ? "" : old.id()),
              name = field(old == null ? "" : old.name()),
              cost = field(old == null ? "0.00" : InventoryService.decimal(old.cost())),
              price = field(old == null ? "0.00" : InventoryService.decimal(old.price())),
              qty = field(old == null ? "0" : String.valueOf(old.stock())),
              reorder = field(old == null ? "5" : String.valueOf(old.reorder()));
          sku.setEditable(old == null);
          qty.setEditable(old == null);
          JComboBox<Choice>
              cat =
                  choices(
                      service.categories().stream().map(x -> new Choice(x.id(), x.name())).toList(),
                      old == null ? "" : old.category()),
              sup =
                  choices(
                      service.suppliers().stream().map(x -> new Choice(x.id(), x.name())).toList(),
                      old == null ? "" : old.supplier());
          JCheckBox active = check("Active product", old == null || old.active());
          addForm(f, 0, "SKU", sku);
          addForm(f, 2, "Product name", name);
          addForm(f, 4, "Category", cat);
          addForm(f, 6, "Supplier", sup);
          addForm(f, 8, "Purchase cost (EUR)", cost);
          addForm(f, 10, "Selling price (EUR)", price);
          addForm(f, 12, old == null ? "Opening quantity" : "Current quantity", qty);
          addForm(f, 14, "Reorder level", reorder);
          if (old != null) addForm(f, 16, "Product status", active);
          if (formDialog(
              old == null ? "Add product" : "Edit product",
              f,
              () ->
                  service.saveProduct(
                      old == null,
                      new Product(
                          sku.getText(),
                          name.getText(),
                          choice(cat),
                          choice(sup),
                          InventoryService.cents(cost.getText()),
                          InventoryService.cents(price.getText()),
                          InventoryService.number(qty.getText()),
                          InventoryService.number(reorder.getText()),
                          active.isSelected())))) showPage("Products");
        });
  }

  void adjust(Product old) {
    JPanel f = stack();
    JTextField target = field(String.valueOf(old.stock())), reason = field("");
    addForm(f, 0, "New stock quantity", target);
    addForm(f, 2, "Reason for adjustment", reason);
    if (formDialog(
        "Adjust " + old.name(),
        f,
        () ->
            service.adjust(old.id(), InventoryService.number(target.getText()), reason.getText())))
      showPage("Products");
  }

  JPanel categories() {
    List<Category> list = service.categories();
    JTable t =
        table(
            new String[] {"Category", "Products", "Available units"},
            list.stream()
                .map(
                    x ->
                        new Object[] {
                          x.name(),
                          service.products().stream()
                              .filter(p -> p.category().equals(x.id()))
                              .count(),
                          service.products().stream()
                              .filter(p -> p.category().equals(x.id()))
                              .mapToLong(Product::stock)
                              .sum()
                        })
                .toArray(Object[][]::new));
    JPanel p = base("Categories", "Organise the inventory catalogue.");
    JTextField q = field("");
    filter(t, q, null, 0);
    JPanel tool = row(label("Search", 12, true, MUTED), q);
    tool.add(
        button(
            "View products",
            false,
            () ->
                guard(
                    () -> {
                      Category category = list.get(selected(t));
                      new InventoryViews(this).categoryProducts(category);
                    })));
    if (service.admin()) {
      tool.add(button("Add category", true, () -> editCategory(null)));
      tool.add(button("Edit", false, () -> guard(() -> editCategory(list.get(selected(t))))));
      tool.add(
          button(
              "Remove",
              false,
              () ->
                  guard(
                      () -> {
                        Category c = list.get(selected(t));
                        if (confirm("Remove " + c.name() + "?")) {
                          service.removeCategory(c.id());
                          showPage(page);
                        }
                      })));
    }
    p.add(tableBody(tool, t));
    return p;
  }

  void editCategory(Category c) {
    JPanel f = stack();
    JTextField name = field(c == null ? "" : c.name());
    addForm(f, 0, "Category name", name);
    if (formDialog(
        "Category", f, () -> service.saveCategory(c == null ? null : c.id(), name.getText())))
      showPage(page);
  }

  JPanel suppliers() {
    List<Supplier> list = service.suppliers();
    JTable t =
        table(
            new String[] {"Supplier", "Email", "Phone", "Products"},
            list.stream()
                .map(
                    x ->
                        new Object[] {
                          x.name(),
                          x.email(),
                          x.phone(),
                          service.products().stream()
                              .filter(p -> p.supplier().equals(x.id()))
                              .count()
                        })
                .toArray(Object[][]::new));
    JPanel p = base("Suppliers", "Manage supplier contacts and procurement relationships.");
    JTextField q = field("");
    filter(t, q, null, 0);
    JPanel tool = row(label("Search", 12, true, MUTED), q);
    if (service.admin())
      tool.add(
          button(
              "Purchase history",
              false,
              () ->
                  guard(
                      () -> {
                        Supplier supplier = list.get(selected(t));
                        showHistory(
                            service.transactions().stream()
                                .filter(
                                    tx ->
                                        tx.type() == MovementType.PURCHASE
                                            && (supplier.id().equals(tx.supplierId())
                                                || tx.supplierId() == null
                                                    && supplier.name().equals(tx.party())))
                                .toList());
                      })));
    if (service.admin()) {
      tool.add(button("Add supplier", true, () -> editSupplier(null)));
      tool.add(button("Edit", false, () -> guard(() -> editSupplier(list.get(selected(t))))));
      tool.add(
          button(
              "Remove",
              false,
              () ->
                  guard(
                      () -> {
                        Supplier s = list.get(selected(t));
                        if (confirm("Remove " + s.name() + "?")) {
                          service.removeSupplier(s.id());
                          showPage(page);
                        }
                      })));
    }
    p.add(tableBody(tool, t));
    return p;
  }

  void editSupplier(Supplier s) {
    JPanel f = stack();
    JTextField name = field(s == null ? "" : s.name()),
        email = field(s == null ? "" : s.email()),
        phone = field(s == null ? "" : s.phone());
    addForm(f, 0, "Supplier name", name);
    addForm(f, 2, "Email", email);
    addForm(f, 4, "Telephone", phone);
    if (formDialog(
        "Supplier",
        f,
        () ->
            service.saveSupplier(
                s == null ? null : s.id(), name.getText(), email.getText(), phone.getText())))
      showPage(page);
  }

  private final Map<String, Long> purchaseCosts = new LinkedHashMap<>();

  private void clearCart() {
    cart.clear();
    purchaseCosts.clear();
  }

  String chosenSupplier = "";
  String payment = "Cash";

  JPanel transactions(boolean purchase) {
    String type = purchase ? "Purchases" : "Sales";
    if (!cartMode.equals(type)) {
      clearCart();
      cartMode = type;
    }
    JPanel p =
        base(
            type,
            purchase
                ? "Receive supplier stock and record purchase transactions."
                : "Create sales and update stock automatically.",
            button(
                "Transaction history",
                false,
                () -> history(purchase ? MovementType.PURCHASE : MovementType.SALE)));
    JPanel body = panel(new BorderLayout(0, 12), WHITE);
    JComboBox<Choice> sup =
        choices(
            service.suppliers().stream().map(x -> new Choice(x.id(), x.name())).toList(),
            chosenSupplier);
    if (purchase && sup.getSelectedItem() != null) chosenSupplier = choice(sup);
    List<Product> list =
        service.products().stream()
            .filter(x -> x.active() && (!purchase || x.supplier().equals(chosenSupplier)))
            .toList();
    JTable catalog =
        table(
            new String[] {"SKU", "Product", purchase ? "Cost" : "Price", "Stock"},
            list.stream()
                .map(
                    x ->
                        new Object[] {
                          x.id(),
                          x.name(),
                          InventoryService.money(purchase ? x.cost() : x.price()),
                          x.stock()
                        })
                .toArray(Object[][]::new));
    widths(catalog, 90, 235, 105, 62);
    JTextField search = field("");
    search.setColumns(18);
    filter(catalog, search, null, 0);
    JSpinner amount = new JSpinner(new SpinnerNumberModel(1, 1, 1000000, 1));
    amount.setPreferredSize(new Dimension(75, 32));
    JPanel tools =
        row(
            label("Search", 12, true, MUTED),
            search,
            label("Qty", 12, true, MUTED),
            amount,
            button(
                "Add",
                true,
                () ->
                    guard(
                        () -> {
                          Product x = list.get(selected(catalog));
                          try {
                            amount.commitEdit();
                          } catch (java.text.ParseException e) {
                            throw new BusinessException("Enter a valid whole quantity.");
                          }
                          int q = (int) amount.getValue();
                          int total = Math.addExact(cart.getOrDefault(x.id(), 0), q);
                          if (total > 1_000_000 || !purchase && total > x.stock())
                            throw new BusinessException(
                                "Requested quantity exceeds available stock or limits.");
                          cart.put(x.id(), total);
                          showPage(type);
                        })));
    if (purchase) {
      JPanel top = row(label("Supplier", 12, true, MUTED), sup);
      body.add(top, BorderLayout.NORTH);
      sup.addActionListener(
          e -> {
            String s = choice(sup);
            if (s.equals(chosenSupplier)) return;
            if (!cart.isEmpty() && !confirm("Changing supplier clears the draft. Continue?")) {
              for (int i = 0; i < sup.getItemCount(); i++)
                if (sup.getItemAt(i).id().equals(chosenSupplier)) {
                  if (sup.getSelectedIndex() != i) {
                    sup.setSelectedIndex(i);
                  }
                  break;
                }
              return;
            }
            chosenSupplier = s;
            clearCart();
            showPage(type);
          });
    }
    JPanel left = tableBody(tools, catalog),
        right = panel(new BorderLayout(0, 12), new Color(247, 248, 250));
    pad(right, 14, 14, 14, 14);
    right.add(
        label(purchase ? "Purchase draft" : "Sales draft", 17, true, INK), BorderLayout.NORTH);
    List<String> keys = new ArrayList<>(cart.keySet());
    JTable order =
        table(
            new String[] {"Product", "Qty", "Amount"},
            keys.stream()
                .map(
                    k -> {
                      Product x = service.product(k);
                      return new Object[] {
                        x.name(),
                        cart.get(k),
                        InventoryService.money(
                            Math.multiplyExact(
                                purchase ? purchaseCosts.getOrDefault(k, x.cost()) : x.price(),
                                cart.get(k)))
                      };
                    })
                .toArray(Object[][]::new));
    widths(order, 230, 65, 110);
    right.add(scroll(order), BorderLayout.CENTER);
    JPanel bottom = panel(new GridLayout(0, 1, 0, 8), new Color(247, 248, 250));
    bottom.add(
        button(
            "Remove selected",
            false,
            () ->
                guard(
                    () -> {
                      String key = keys.get(selected(order));
                      cart.remove(key);
                      purchaseCosts.remove(key);
                      showPage(type);
                    })));
    bottom.add(
        button(
            "Edit selected",
            false,
            () ->
                guard(
                    () -> {
                      String key = keys.get(selected(order));
                      Product item = service.product(key);
                      JPanel form = stack();
                      JTextField quantity = field(Integer.toString(cart.get(key)));
                      JTextField price =
                          field(
                              InventoryService.decimal(
                                  purchaseCosts.getOrDefault(key, item.cost())));
                      addForm(form, 0, "Quantity", quantity);
                      if (purchase) addForm(form, 2, "Unit cost (EUR)", price);
                      if (formDialog(
                          item.name(),
                          form,
                          () -> {
                            int units = InventoryService.number(quantity.getText());
                            if (units < 1 || units > 1_000_000 || !purchase && units > item.stock())
                              throw new BusinessException(
                                  "Requested quantity exceeds available stock or limits.");
                            if (purchase) {
                              long cost = InventoryService.cents(price.getText());
                              if (cost < 0 || cost > 100_000_000)
                                throw new BusinessException(
                                    "Unit cost must be between 0 and 1,000,000 EUR.");
                              purchaseCosts.put(key, cost);
                            }
                            cart.put(key, units);
                          })) showPage(type);
                    })));
    long total =
        keys.stream()
            .mapToLong(
                k ->
                    Math.multiplyExact(
                        purchase
                            ? purchaseCosts.getOrDefault(k, service.product(k).cost())
                            : service.product(k).price(),
                        cart.get(k)))
            .sum();
    bottom.add(label("Total: " + InventoryService.money(total), 24, true, INK));
    if (!purchase) {
      JComboBox<String> method = new JComboBox<>(new String[] {"Cash", "Card", "Bank transfer"});
      method.setSelectedItem(payment);
      method.addActionListener(e -> payment = String.valueOf(method.getSelectedItem()));
      bottom.add(method);
    }
    bottom.add(
        button(
            purchase ? "Receive stock" : "Complete sale",
            true,
            () ->
                guard(
                    () -> {
                      if (cart.isEmpty()) throw new BusinessException("Add at least one product.");
                      if (!confirm(purchase ? "Receive this purchase?" : "Complete this sale?"))
                        return;
                      Transaction t =
                          purchase
                              ? service.purchase(cart, chosenSupplier, purchaseCosts)
                              : service.sale(cart, payment);
                      clearCart();
                      showPage(type);
                      if (confirm("Transaction " + t.id() + " completed. View receipt?"))
                        receipt(t);
                    })));
    bottom.add(
        button(
            "Clear draft",
            false,
            () -> {
              if (cart.isEmpty() || confirm("Clear the current draft?")) {
                clearCart();
                showPage(type);
              }
            }));
    right.add(bottom, BorderLayout.SOUTH);
    JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
    split.setResizeWeight(.60);
    split.setBorder(null);
    split.setDividerSize(10);
    body.add(split);
    p.add(body);
    return p;
  }

  void history(MovementType type) {
    List<Transaction> list = service.transactions().stream().filter(x -> x.type() == type).toList();
    showHistory(list);
  }

  private void showHistory(List<Transaction> list) {
    JTable t = transactionTable(list);
    widths(t, 105, 85, 155, 155, 55, 95, 110);
    JDialog d = new JDialog(this, "Transaction history", true);
    JPanel b = panel(new BorderLayout(0, 12), WHITE);
    pad(b, 18, 18, 18, 18);
    b.add(scroll(t));
    b.add(
        row(
            button("View receipt", true, () -> guard(() -> receipt(list.get(selected(t))))),
            button("Export CSV", false, () -> exportTable(t, "transactions.csv")),
            button("Close", false, d::dispose)),
        BorderLayout.SOUTH);
    d.setContentPane(b);
    d.setSize(850, 460);
    d.setLocationRelativeTo(this);
    d.setVisible(true);
  }

  JTable transactionTable(List<Transaction> list) {
    return table(
        new String[] {"Reference", "Type", "Date", "Payment / supplier", "Units", "Amount", "User"},
        list.stream()
            .map(
                x ->
                    new Object[] {
                      x.id(),
                      x.type().name(),
                      dateFmt.format(x.date()),
                      x.party(),
                      x.units(),
                      InventoryService.money(x.total()),
                      x.actor()
                    })
            .toArray(Object[][]::new));
  }

  void receipt(Transaction t) {
    JTable table =
        table(
            new String[] {"SKU", "Product", "Qty", "Unit price", "Total"},
            t.lines().stream()
                .map(
                    x ->
                        new Object[] {
                          x.productId(),
                          x.productName(),
                          x.quantity(),
                          InventoryService.money(x.unitPrice()),
                          InventoryService.money(x.total())
                        })
                .toArray(Object[][]::new));
    widths(table, 90, 235, 58, 95, 95);
    JDialog d = new JDialog(this, "Transaction " + t.id(), true);
    JPanel b = panel(new BorderLayout(0, 12), WHITE);
    pad(b, 18, 18, 18, 18);
    JPanel h = panel(new GridLayout(3, 1, 0, 4), WHITE);
    h.add(label(t.type() + "  " + t.id(), 20, true, INK));
    h.add(label(dateFmt.format(t.date()) + " · " + t.party(), 13, false, MUTED));
    h.add(label("Total: " + InventoryService.money(t.total()), 17, true, BLUE));
    b.add(h, BorderLayout.NORTH);
    b.add(scroll(table));
    b.add(
        row(
            button(
                "Save receipt", true, () -> saveText("receipt-" + t.id() + ".txt", receiptText(t))),
            button("Close", false, d::dispose)),
        BorderLayout.SOUTH);
    d.setContentPane(b);
    d.setSize(650, 410);
    d.setLocationRelativeTo(this);
    d.setVisible(true);
  }

  String receiptText(Transaction t) {
    StringBuilder s =
        new StringBuilder("SmartStock\n")
            .append(service.workspace())
            .append("\n")
            .append(t.type())
            .append(" ")
            .append(t.id())
            .append("\n")
            .append(dateFmt.format(t.date()))
            .append("\n")
            .append(t.party())
            .append("\n\n");
    for (Line x : t.lines())
      s.append(x.productName())
          .append("  x ")
          .append(x.quantity())
          .append("  ")
          .append(InventoryService.money(x.total()))
          .append("\n");
    return s.append("\nTotal: ").append(InventoryService.money(t.total())).append("\n").toString();
  }

  JPanel reports() {
    JPanel p = base("Reports", "Review recorded transactions and export results.");
    JPanel b = panel(new BorderLayout(0, 12), WHITE);
    JTextField start = field(LocalDate.now().minusDays(30).toString()),
        end = field(LocalDate.now().toString());
    start.setColumns(10);
    end.setColumns(10);
    JComboBox<String> types =
        new JComboBox<>(new String[] {"All", "SALE", "PURCHASE", "OPENING", "ADJUSTMENT"});
    JPanel view = panel(new BorderLayout(0, 12), WHITE);
    Runnable reload =
        () ->
            guard(
                () -> {
                  LocalDate a, z;
                  try {
                    a = LocalDate.parse(start.getText().trim());
                    z = LocalDate.parse(end.getText().trim());
                  } catch (Exception e) {
                    throw new BusinessException("Use dates in YYYY-MM-DD format.");
                  }
                  if (a.isAfter(z))
                    throw new BusinessException("Start date must not be after end date.");
                  String type = String.valueOf(types.getSelectedItem());
                  List<Transaction> list =
                      service.transactions().stream()
                          .filter(
                              t ->
                                  !t.date().toLocalDate().isBefore(a)
                                      && !t.date().toLocalDate().isAfter(z)
                                      && (type.equals("All") || t.type().name().equals(type)))
                          .toList();
                  JTable t = transactionTable(list);
                  view.removeAll();
                  JPanel stats = panel(new GridLayout(1, 3, 10, 0), WHITE);
                  stats.add(
                      metric(
                          "Sales revenue",
                          InventoryService.money(
                              list.stream()
                                  .filter(x -> x.type() == MovementType.SALE)
                                  .mapToLong(Transaction::total)
                                  .sum()),
                          "Selected results",
                          GREEN,
                          new Color(234, 245, 238)));
                  stats.add(
                      metric(
                          "Purchase cost",
                          InventoryService.money(
                              list.stream()
                                  .filter(x -> x.type() == MovementType.PURCHASE)
                                  .mapToLong(Transaction::total)
                                  .sum()),
                          "Selected results",
                          PLUM,
                          new Color(242, 237, 249)));
                  stats.add(
                      metric(
                          "Transactions",
                          String.valueOf(list.size()),
                          "Selected results",
                          BLUE,
                          new Color(234, 240, 250)));
                  view.add(stats, BorderLayout.NORTH);
                  view.add(scroll(t));
                  view.add(
                      row(
                          button(
                              "View transaction",
                              false,
                              () -> guard(() -> receipt(list.get(selected(t))))),
                          button(
                              "Product performance",
                              false,
                              () -> new InventoryViews(this).performance(a, z)),
                          button(
                              "Export CSV", true, () -> exportTable(t, "transaction-report.csv"))),
                      BorderLayout.SOUTH);
                  view.revalidate();
                  view.repaint();
                });
    b.add(
        row(
            label("From", 12, true, MUTED),
            start,
            label("To", 12, true, MUTED),
            end,
            types,
            button("Apply", true, reload)),
        BorderLayout.NORTH);
    b.add(view);
    reload.run();
    p.add(b);
    return p;
  }

  JPanel activity() {
    List<Audit> list = service.audits();
    JTable t =
        table(
            new String[] {"Date", "User", "Action", "Detail"},
            list.stream()
                .map(
                    x -> new Object[] {dateFmt.format(x.date()), x.actor(), x.action(), x.detail()})
                .toArray(Object[][]::new));
    JPanel p =
        base(
            "Activity history",
            "Review recorded changes made by workspace users.",
            button("Export CSV", false, () -> exportTable(t, "activity.csv")));
    JTextField q = field("");
    JComboBox<String> actions =
        new JComboBox<>(
            Stream.concat(Stream.of("All"), list.stream().map(Audit::action).distinct().sorted())
                .toArray(String[]::new));
    filter(t, q, actions, 2);
    p.add(tableBody(row(label("Search", 12, true, MUTED), q, actions), t));
    return p;
  }

  JPanel users() {
    List<Account> list = service.accounts();
    JTable t =
        table(
            new String[] {"Username", "Full name", "Role", "Status"},
            list.stream()
                .map(
                    x ->
                        new Object[] {
                          x.id(), x.name(), x.role().name(), x.active() ? "Active" : "Disabled"
                        })
                .toArray(Object[][]::new));
    JPanel p =
        base(
            "Users",
            "Manage staff access and administrator permissions.",
            button("Add user", true, () -> editUser(null)));
    p.add(
        tableBody(
            row(button("Edit selected", false, () -> guard(() -> editUser(list.get(selected(t)))))),
            t));
    return p;
  }

  void editUser(Account a) {
    JPanel f = stack();
    JTextField user = field(a == null ? "" : a.id()), name = field(a == null ? "" : a.name());
    user.setEditable(a == null);
    JComboBox<Role> role = new JComboBox<>(Role.values());
    role.setSelectedItem(a == null ? Role.STAFF : a.role());
    JPasswordField pass = password();
    JCheckBox active = check("Account enabled", a == null || a.active());
    addForm(f, 0, "Username", user);
    addForm(f, 2, "Full name", name);
    addForm(f, 4, "Role", role);
    addForm(f, 6, a == null ? "Password" : "New password (leave blank to keep)", pass);
    addForm(f, 8, "Access", active);
    if (formDialog(
        "User account",
        f,
        () -> {
          char[] pw = pass.getPassword();
          try {
            service.saveAccount(
                user.getText(),
                name.getText(),
                (Role) role.getSelectedItem(),
                pw,
                active.isSelected(),
                a == null);
          } finally {
            Arrays.fill(pw, '\0');
            pass.setText("");
          }
        })) showPage(page);
  }

  JPanel settings() {
    JPanel p = base("Settings", "Configure the workspace and your account.");
    JPanel f = stack();
    JTextField ws = field(service.workspace());
    ws.setEditable(service.admin());
    addForm(f, 0, "Workspace name", ws);
    if (service.admin())
      addForm(
          f,
          2,
          "Workspace preferences",
          button(
              "Save workspace name",
              true,
              () ->
                  guard(
                      () -> {
                        service.setWorkspace(ws.getText());
                        showPage(page);
                        info("Workspace name saved.");
                      })));
    addForm(f, 4, "Currency", label("EUR", 15, false, INK));
    addForm(f, 6, "Storage", label("Local SQLite database", 15, false, INK));
    addForm(
        f,
        8,
        "Account",
        button(
            "Change password",
            false,
            () -> {
              JPanel form = stack();
              JPasswordField old = password(), newer = password(), repeat = password();
              addForm(form, 0, "Current password", old);
              addForm(form, 2, "New password", newer);
              addForm(form, 4, "Confirm new password", repeat);
              if (formDialog(
                  "Change password",
                  form,
                  () -> {
                    char[] a = old.getPassword(), b = newer.getPassword(), c = repeat.getPassword();
                    try {
                      if (!Arrays.equals(b, c))
                        throw new BusinessException("Passwords do not match.");
                      service.changePassword(a, b);
                    } finally {
                      Arrays.fill(a, '\0');
                      Arrays.fill(b, '\0');
                      Arrays.fill(c, '\0');
                    }
                  })) info("Password changed.");
            }));
    JPanel center = panel(new FlowLayout(FlowLayout.LEFT, 0, 0), WHITE);
    center.add(f);
    p.add(center);
    return p;
  }

  void exportTable(JTable t, String file) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < t.getColumnCount(); i++) {
      if (i > 0) b.append(',');
      b.append(csv(t.getColumnName(i)));
    }
    b.append('\n');
    for (int r = 0; r < t.getRowCount(); r++) {
      for (int c = 0; c < t.getColumnCount(); c++) {
        if (c > 0) b.append(',');
        b.append(csv(String.valueOf(t.getValueAt(r, c))));
      }
      b.append('\n');
    }
    saveText(file, b.toString());
  }

  static String csv(String x) {
    if (x.matches("(?s)^[\\s\\p{Z}]*[=+@-].*")
        || !x.isEmpty() && "\t\r\n".indexOf(x.charAt(0)) >= 0) x = "'" + x;
    return "\"" + x.replace("\"", "\"\"") + "\"";
  }

  void saveText(String file, String value) {
    Path exports;
    try {
      exports = Files.createDirectories(Main.workspaceDirectory().resolve("exports"));
    } catch (IOException e) {
      info("Could not open the workspace export directory.");
      return;
    }
    JFileChooser chooser = new JFileChooser(exports.toFile());
    chooser.setSelectedFile(exports.resolve(file).toFile());
    if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
    Path path = chooser.getSelectedFile().toPath();
    if (Files.exists(path) && !confirm("Replace the existing file?")) return;
    guard(
        () -> {
          try {
            Files.writeString(path, value, StandardCharsets.UTF_8);
            info("Saved to " + path.getFileName());
          } catch (IOException e) {
            throw new BusinessException("Could not save the selected file.");
          }
        });
  }
}

final class RevenueChart extends JComponent {
  private final InventoryService service;

  RevenueChart(InventoryService s) {
    service = s;
    setPreferredSize(new Dimension(350, 175));
    setToolTipText("Daily recorded sales revenue in euros");
  }

  protected void paintComponent(Graphics g) {
    super.paintComponent(g);
    Graphics2D d = (Graphics2D) g.create();
    d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    int w = getWidth(), h = getHeight();
    if (w < 100 || h < 60) {
      d.dispose();
      return;
    }
    long[] v = new long[7];
    LocalDate today = LocalDate.now();
    for (int i = 0; i < 7; i++) {
      LocalDate day = today.minusDays(6 - i);
      v[i] = service.revenue(day, day);
    }
    long max = Math.max(100, Arrays.stream(v).max().orElse(100));
    int left = 65, right = w - 15, top = 12, bottom = h - 28;
    d.setFont(new Font("Segoe UI", Font.PLAIN, 11));
    for (int i = 0; i <= 4; i++) {
      int y = bottom - (bottom - top) * i / 4;
      d.setColor(new Color(231, 234, 239));
      d.drawLine(left, y, right, y);
      d.setColor(Window.MUTED);
      d.drawString(String.format(Locale.ENGLISH, "%.0f", max * i / 400.0), 7, y + 4);
    }
    int lastX = 0, lastY = 0;
    for (int i = 0; i < 7; i++) {
      int x = left + (right - left) * i / 6,
          y = bottom - (int) ((bottom - top) * (double) v[i] / max);
      d.setColor(Window.BLUE);
      d.setStroke(new BasicStroke(2));
      if (i > 0) d.drawLine(lastX, lastY, x, y);
      d.fillOval(x - 4, y - 4, 8, 8);
      d.setColor(Window.MUTED);
      String day =
          today.minusDays(6 - i).format(DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH));
      d.drawString(day, x - d.getFontMetrics().stringWidth(day) / 2, bottom + 18);
      lastX = x;
      lastY = y;
    }
    d.dispose();
  }
}
