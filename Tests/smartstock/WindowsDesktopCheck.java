package smartstock;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class WindowsDesktopCheck {
  private static Robot robot;
  private static Path evidence;
  private static String password;
  private static int checks;
  private static Process recording;
  private static Path exportFile;

  public static void main(String[] args) throws Exception {
    try {
      evidence = Files.createDirectories(Path.of(args[0]));
      Path data = Files.createTempDirectory("smartstock-robot");
      password = java.util.UUID.randomUUID().toString();
      robot = new Robot();
      robot.setAutoDelay(60);
      System.setProperty("smartstock.data", data.toString());
      Main.main(new String[0]);
      JButton create = button("Create workspace");
      onEdt(
          () -> {
            Window w = frameNow();
            w.setAlwaysOnTop(true);
            w.toFront();
            return null;
          });
      robot.delay(850);
      snap("Administrator initialization", frame());
      List<JTextField> fields = all(frame(), JTextField.class);
      type(fields.get(0), "demo_admin");
      type(fields.get(1), "Demo Administrator");
      type(fields.get(2), "Demonstration warehouse");
      type(fields.get(3), password);
      type(fields.get(4), password);
      click(create);
      button("New sale");
      exportFile = data.resolve("exports/demo-products.csv");
      if (args.length == 3) {
        click(button("Sign out"));
        click(button("Yes"));
        button("Sign in");
        startRecording(args[1], args[2]);
        login();
      }
      check(
          onEdt(() -> list(frameNow(), RevenueChart.class).get(0).getHeight() >= 60),
          "Dashboard chart has room to render");
      snap("Dashboard", frame());
      for (String nav :
          List.of(
              "Products",
              "Inventory",
              "Categories",
              "Suppliers",
              "Reports",
              "Activity history",
              "Users")) {
        click(button(nav));
        snap(nav, frame());
        check(
            !all(frame(), JTable.class).isEmpty(), nav + " displays a table after a desktop click");
      }
      click(button("Categories"));
      select(all(frame(), JTable.class).get(0), 0);
      click(button("View products"));
      snap("Category products", dialog("Electronics"));
      click(button("Close"));
      click(button("Suppliers"));
      click(button("Add supplier"));
      snap("Supplier form", dialog("Supplier"));
      click(button("Cancel"));
      click(button("Inventory"));
      var inventoryCombos = all(frame(), JComboBox.class);
      choose(inventoryCombos.get(0), KeyEvent.VK_END);
      check(
          all(frame(), JTable.class).get(0).getRowCount() == 1,
          "Out-of-stock filter isolates the depleted item");
      snap("Out of stock filter", frame());
      choose(inventoryCombos.get(0), KeyEvent.VK_UP);
      check(
          all(frame(), JTable.class).get(0).getRowCount() > 0,
          "Low-stock filter lists replenishment items");
      snap("Low stock filter", frame());
      click(button("Reports"));
      var reportFields = all(frame(), JTextField.class);
      type(reportFields.get(0), "not-a-date");
      click(button("Apply"));
      snap("Invalid report date", dialog("Check the details"));
      click(button("OK"));
      String today = java.time.LocalDate.now().toString();
      type(reportFields.get(0), today);
      type(reportFields.get(1), today);
      click(button("Apply"));
      snap("Date filtered reports", frame());
      click(button("Product performance"));
      snap("Product performance", dialog("Product performance"));
      click(button("Close"));
      click(button("Products"));
      var filters = all(frame(), JComboBox.class);
      choose(filters.get(0), KeyEvent.VK_DOWN);
      check(all(frame(), JTable.class).get(0).getRowCount() == 4, "Electronics category filter");
      snap("Product category filter", frame());
      click(button("Add product"));
      JDialog add = dialog("Add product");
      snap("Product creation", add);
      click(button("Save"));
      snap("Required SKU validation", dialog("Check the details"));
      click(button("OK"));
      var newFields = all(add, JTextField.class);
      type(newFields.get(0), "EL-1001");
      type(newFields.get(1), "Duplicate item");
      click(button("Save"));
      snap("Duplicate SKU validation", dialog("Check the details"));
      click(button("OK"));
      click(button("Cancel"));
      click(button("Categories"));
      click(button("Add category"));
      snap("Category form", dialog("Category"));
      click(button("Cancel"));
      click(button("Products"));
      List<JTextField> searchFields = all(frame(), JTextField.class);
      type(searchFields.get(0), "mouse");
      snap("Product search", frame());
      check(
          all(frame(), JTable.class).get(0).getRowCount() == 1, "Product search narrows the table");
      select(all(frame(), JTable.class).get(0), 0);
      click(button("Edit"));
      JDialog editor = dialog("Edit product");
      snap("Product editing", editor);
      List<JTextField> productFields = all(editor, JTextField.class);
      type(productFields.get(1), "Wireless mouse M240 Demo");
      click(button("Save"));
      check(
          all(frame(), JTable.class).get(0).getRowCount() == 12,
          "Product edit returns to catalogue");
      click(button("Export CSV"));
      JFileChooser chooser =
          await(
              () -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                  List<JFileChooser> candidates = list(w, JFileChooser.class);
                  if (!candidates.isEmpty()) return candidates.get(0);
                }
                return null;
              });
      snap("CSV export dialog", SwingUtilities.getWindowAncestor(chooser));
      List<JTextField> fileFields = all(chooser, JTextField.class);
      type(fileFields.get(fileFields.size() - 1), exportFile.getFileName().toString());
      click(button("Save"));
      click(button("OK"));
      check(
          Files.readString(exportFile).contains("Wireless mouse M240 Demo"),
          "CSV export contains edited product");
      click(button("Settings"));
      JButton save = button("Save workspace name");
      Rectangle rect = box(save);
      check(
          robot.getPixelColor(rect.x + 5, rect.y + 5).equals(Window.BLUE),
          "Save workspace name has a blue fill");
      snap("Settings", frame());
      type(all(frame(), JTextField.class).get(0), "Demo Central warehouse");
      click(save);
      click(button("OK"));
      check(
          onEdt(() -> frameNow().workspace.getText().contains("Demo Central warehouse")),
          "Workspace rename");
      click(button("Purchases"));
      JTable catalog = all(frame(), JTable.class).get(0);
      select(catalog, 0);
      click(button("Add"));
      select(all(frame(), JTable.class).get(0), 1);
      click(button("Add"));
      select(all(frame(), JTable.class).get(1), 0);
      click(button("Edit selected"));
      var costEditor = dialog("Wireless mouse M240 Demo");
      snap("Purchase cost editor", costEditor);
      type(all(costEditor, JTextField.class).get(1), "15.25");
      click(button("Save"));
      snap("Purchase draft", frame());
      complete("Receive stock", "Purchase receipt");
      click(button("Suppliers"));
      select(all(frame(), JTable.class).get(0), 0);
      click(button("Purchase history"));
      var supplierHistory = dialog("Transaction history");
      check(
          all(supplierHistory, JTable.class).get(0).getRowCount() == 1,
          "Supplier purchase history shows the new receipt");
      snap("Supplier purchase history", supplierHistory);
      click(button("Close"));
      click(button("Sales"));
      select(all(frame(), JTable.class).get(0), 0);
      click(button("Add"));
      select(all(frame(), JTable.class).get(0), 1);
      click(button("Add"));
      snap("Multi-item sale draft", frame());
      complete("Complete sale", "Sales receipt");
      click(button("Inventory"));
      JTabbedPane tabs = all(frame(), JTabbedPane.class).get(0);
      Point tab =
          onEdt(
              () -> {
                Rectangle b = tabs.getBoundsAt(1);
                Point p = tabs.getLocationOnScreen();
                return new Point(p.x + b.x + b.width / 2, p.y + b.y + b.height / 2);
              });
      click(tab);
      snap("Stock movement history", frame());
      click(button("Users"));
      click(button("Add user"));
      JDialog account = dialog("User account");
      var userFields = all(account, JTextField.class);
      String staffPassword = java.util.UUID.randomUUID().toString();
      type(userFields.get(0), "demo_staff");
      type(userFields.get(1), "Demo Staff");
      type(userFields.get(2), staffPassword);
      click(button("Save"));
      check(
          all(frame(), JTable.class).get(0).getRowCount() == 2,
          "Administrator creates staff via GUI");
      click(button("Sign out"));
      click(button("Yes"));
      button("Sign in");
      type(all(frame(), JTextField.class).get(0), "demo_staff");
      type(all(frame(), JTextField.class).get(1), staffPassword);
      click(button("Sign in"));
      button("New sale");
      check(
          onEdt(
              () ->
                  !frameNow().links.containsKey("Users")
                      && !frameNow().links.containsKey("Purchases")),
          "Staff navigation hides administrator operations");
      snap("Staff dashboard", frame());
      click(button("Settings"));
      check(
          !all(frame(), JTextField.class).get(0).isEditable(), "Staff cannot edit workspace name");
      snap("Staff settings permissions", frame());
      JButton signOut = button("Sign out");
      click(signOut);
      click(button("Yes"));
      button("Sign in");
      snap("Login", frame());
      List<JTextField> login = all(frame(), JTextField.class);
      type(login.get(0), "demo_admin");
      type(login.get(1), password);
      click(button("Sign in"));
      button("New sale");
      check(
          Files.size(data.resolve("workspace.sqlite")) > 0,
          "SQLite database created by graphical startup");
      Window old = frame();
      onEdt(
          () -> {
            old.storage.close();
            return null;
          });
      Main.main(new String[0]);
      button("Sign in");
      onEdt(
          () -> {
            old.dispose();
            return null;
          });
      login();
      check(
          onEdt(() -> frameNow().workspace.getText().contains("Demo Central warehouse")),
          "Workspace settings survive application reinitialization");
      click(button("Sales"));
      click(button("Transaction history"));
      JDialog history = dialog("Transaction history");
      check(
          all(history, JTable.class).get(0).getRowCount() == 8,
          "Completed sales survive application reinitialization");
      snap("Persisted sales history", history);
      click(button("Close"));
      click(button("Overview"));
      System.out.println("Desktop checks passed: " + checks);
      stopRecording();
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      stopRecording();
      System.exit(1);
    }
  }

  private static void login() throws Exception {
    JPasswordField pass =
        await(
            () -> {
              for (java.awt.Window w : java.awt.Window.getWindows()) {
                List<JPasswordField> values = list(w, JPasswordField.class);
                if (!values.isEmpty()) return values.get(0);
              }
              return null;
            });
    List<JTextField> login = all(SwingUtilities.getWindowAncestor(pass), JTextField.class);
    type(login.get(0), "demo_admin");
    type(pass, password);
    click(button("Sign in"));
    button("New sale");
  }

  private static JDialog dialog(String title) throws Exception {
    return await(
        () ->
            java.util.Arrays.stream(java.awt.Window.getWindows())
                .filter(w -> w.isShowing() && w instanceof JDialog d && d.getTitle().equals(title))
                .map(w -> (JDialog) w)
                .findFirst()
                .orElse(null));
  }

  private static void startRecording(String ffmpeg, String destination) throws Exception {
    Rectangle r = box(frame());
    recording =
        new ProcessBuilder(
                ffmpeg,
                "-hide_banner",
                "-loglevel",
                "error",
                "-y",
                "-f",
                "gdigrab",
                "-framerate",
                "30",
                "-offset_x",
                Integer.toString(r.x + 8),
                "-offset_y",
                Integer.toString(r.y),
                "-video_size",
                (r.width - 16) + "x" + (r.height - 8),
                "-draw_mouse",
                "1",
                "-i",
                "desktop",
                "-an",
                "-c:v",
                "libx264",
                "-r",
                "30",
                "-fps_mode",
                "cfr",
                "-preset",
                "ultrafast",
                "-crf",
                "21",
                "-pix_fmt",
                "yuv420p",
                "-movflags",
                "+faststart",
                destination)
            .redirectError(Path.of(destination + ".log").toFile())
            .start();
    robot.delay(1500);
    if (!recording.isAlive()) throw new IllegalStateException("Screen recorder did not start");
  }

  private static void stopRecording() {
    if (recording == null) return;
    try {
      recording.getOutputStream().write('q');
      recording.getOutputStream().flush();
      recording.waitFor(12, java.util.concurrent.TimeUnit.SECONDS);
    } catch (Exception error) {
      System.err.println(error.getMessage());
    }
  }

  private static void complete(String action, String filename) throws Exception {
    click(button(action));
    click(button("Yes"));
    click(button("Yes"));
    button("Save receipt");
    JDialog receipt =
        await(
            () ->
                java.util.Arrays.stream(java.awt.Window.getWindows())
                    .filter(
                        w ->
                            w.isShowing()
                                && w instanceof JDialog d
                                && d.getTitle().startsWith("Transaction "))
                    .map(w -> (JDialog) w)
                    .findFirst()
                    .orElse(null));
    check(
        all(receipt, JTable.class).get(0).getRowCount() == 2,
        filename + " contains both line items");
    snap(filename, receipt);
    click(button("Close"));
  }

  private static void check(boolean result, String name) {
    if (!result) throw new AssertionError(name);
    checks++;
    System.out.println("PASS " + name);
  }

  private static void select(JTable table, int row) throws Exception {
    Point p =
        onEdt(
            () -> {
              Rectangle b = table.getCellRect(row, 0, true);
              Point origin = table.getLocationOnScreen();
              return new Point(origin.x + b.x + 12, origin.y + b.y + b.height / 2);
            });
    click(p);
  }

  private static void snap(String name, Component window) throws Exception {
    robot.mouseMove(1, 1);
    robot.delay(recording == null ? 250 : 1550);
    Rectangle r = box(window);
    Rectangle work = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    if (!work.contains(r)) throw new AssertionError("Window exceeds desktop bounds " + r);
    if (window instanceof JFrame) r = new Rectangle(r.x + 8, r.y, r.width - 16, r.height - 8);
    ImageIO.write(robot.createScreenCapture(r), "png", evidence.resolve(name + ".png").toFile());
  }

  private static Window frame() throws Exception {
    return await(WindowsDesktopCheck::frameNow);
  }

  private static Window frameNow() {
    for (java.awt.Window w : java.awt.Window.getWindows())
      if (w instanceof Window f && f.isShowing()) return f;
    return null;
  }

  private static JButton button(String text) throws Exception {
    return await(
        () -> {
          java.awt.Window[] windows = java.awt.Window.getWindows();
          for (int i = windows.length - 1; i >= 0; i--) {
            for (JButton candidate : list(windows[i], JButton.class))
              if (text.equals(candidate.getText())) return candidate;
          }
          return null;
        });
  }

  private static void type(Component field, String value) throws Exception {
    click(field);
    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value), null);
    chord(KeyEvent.VK_A);
    chord(KeyEvent.VK_V);
    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(""), null);
  }

  private static void choose(Component combo, int key) throws Exception {
    click(combo);
    robot.keyPress(key);
    robot.keyRelease(key);
    robot.keyPress(KeyEvent.VK_ENTER);
    robot.keyRelease(KeyEvent.VK_ENTER);
    robot.delay(350);
  }

  private static void chord(int key) {
    robot.keyPress(KeyEvent.VK_CONTROL);
    robot.keyPress(key);
    robot.keyRelease(key);
    robot.keyRelease(KeyEvent.VK_CONTROL);
    robot.delay(150);
  }

  private static void click(Component component) throws Exception {
    Rectangle r = box(component);
    click(new Point(r.x + r.width / 2, r.y + r.height / 2));
  }

  private static void click(Point p) {
    if (recording != null) {
      Point start = MouseInfo.getPointerInfo().getLocation();
      for (int step = 1; step <= 4; step++)
        robot.mouseMove(start.x + (p.x - start.x) * step / 4, start.y + (p.y - start.y) * step / 4);
    } else robot.mouseMove(p.x, p.y);
    robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
    robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    robot.delay(recording == null ? 260 : 920);
  }

  private static Rectangle box(Component c) throws Exception {
    return onEdt(() -> new Rectangle(c.getLocationOnScreen(), c.getSize()));
  }

  private static <T> T await(Callable<T> find) throws Exception {
    for (int attempt = 0; attempt < 50; attempt++) {
      T result = onEdt(find);
      if (result != null) return result;
      robot.delay(120);
    }
    throw new AssertionError("Expected graphical control did not appear");
  }

  private static <T extends Component> List<T> all(Component root, Class<T> type) throws Exception {
    return onEdt(() -> list(root, type));
  }

  private static <T extends Component> List<T> list(Component root, Class<T> type) {
    List<T> result = new ArrayList<>();
    if (!root.isShowing()) return result;
    if (type.isInstance(root)) result.add(type.cast(root));
    if (root instanceof Container parent)
      for (Component child : parent.getComponents()) result.addAll(list(child, type));
    return result;
  }

  private static <T> T onEdt(Callable<T> call) throws Exception {
    var task = new FutureTask<>(call);
    SwingUtilities.invokeAndWait(task);
    return task.get();
  }
}
