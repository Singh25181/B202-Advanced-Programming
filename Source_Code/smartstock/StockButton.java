package smartstock;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Rectangle;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicButtonUI;

final class StockButton extends JButton {
  private final boolean primary;
  private final boolean navigation;

  StockButton(String text, boolean primary, boolean navigation) {
    super(text);
    this.primary = primary;
    this.navigation = navigation;
    setFont(new Font("Segoe UI", navigation ? Font.PLAIN : Font.BOLD, navigation ? 14 : 13));
    setBorder(new EmptyBorder(navigation ? 7 : 8, navigation ? 12 : 14, navigation ? 7 : 8, 14));
    setOpaque(false);
    setContentAreaFilled(false);
    setRolloverEnabled(true);
    setFocusPainted(false);
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
  }

  @Override
  public void updateUI() {
    setUI(
        new BasicButtonUI() {
          @Override
          protected void paintText(
              Graphics g, javax.swing.AbstractButton button, Rectangle bounds, String text) {
            g.setColor(button.getForeground());
            javax.swing.plaf.basic.BasicGraphicsUtils.drawStringUnderlineCharAt(
                g,
                text,
                button.getDisplayedMnemonicIndex(),
                bounds.x,
                bounds.y + g.getFontMetrics().getAscent());
          }
        });
  }

  @Override
  public Color getForeground() {
    return !isEnabled()
        ? Window.MUTED
        : primary ? Color.WHITE : navigation && isSelected() ? Window.BLUE : Window.INK;
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    ButtonModel model = getModel();
    Color fill;
    if (!isEnabled()) {
      fill = Window.NAV;
    } else if (primary) {
      fill =
          model.isArmed() && model.isPressed()
              ? new Color(29, 58, 104)
              : model.isRollover() ? new Color(36, 67, 119) : Window.BLUE;
    } else if (model.isArmed() && model.isPressed()) {
      fill = new Color(207, 220, 239);
    } else if (model.isSelected()) {
      fill = new Color(221, 229, 241);
    } else if (model.isRollover()) {
      fill = new Color(231, 236, 245);
    } else {
      fill = navigation ? Window.NAV : Color.WHITE;
    }

    graphics.setColor(fill);
    graphics.fillRect(0, 0, getWidth(), getHeight());
    if (!navigation) {
      graphics.setColor(primary && isEnabled() ? Window.BLUE : Window.BORDER);
      graphics.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
    }
    if (hasFocus()) {
      graphics.setColor(primary && isEnabled() ? Color.WHITE : Window.BLUE);
      graphics.drawRect(3, 3, getWidth() - 7, getHeight() - 7);
    }
    super.paintComponent(graphics);
  }
}
