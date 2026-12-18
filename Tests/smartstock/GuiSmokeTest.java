package smartstock;

import java.awt.*;
import java.util.List;
import javax.swing.*;

public final class GuiSmokeTest {
  public static void main(String[] args) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          InventoryService s = new InventoryService(new MemoryStorage());
          s.setup("admin", "Demo Admin", "demo-pass123".toCharArray(), "Test warehouse", true);
          Window w = new Window(s, new MemoryStorage());
          w.shell();
          w.setVisible(true);
          for (String p :
              List.of(
                  "Overview",
                  "Products",
                  "Categories",
                  "Suppliers",
                  "Purchases",
                  "Sales",
                  "Reports",
                  "Activity history",
                  "Users",
                  "Settings")) {
            w.showPage(p);
            w.validate();
            w.getRootPane().paintImmediately(0, 0, w.getWidth(), w.getHeight());
            System.out.println("PASS: " + p);
          }
          s.saveAccount(
              "staff", "Demo staff", Role.STAFF, "staff-pass123".toCharArray(), true, true);
          s.logout();
          s.login("staff", "staff-pass123".toCharArray());
          w.shell();
          for (String p :
              List.of(
                  "Overview",
                  "Products",
                  "Categories",
                  "Suppliers",
                  "Sales",
                  "Reports",
                  "Settings")) {
            w.showPage(p);
            w.validate();
            System.out.println("PASS: Staff " + p);
          }
          w.dispose();
        });
    System.out.println("Total GUI screens opened: 17");
    System.exit(0);
  }
}
