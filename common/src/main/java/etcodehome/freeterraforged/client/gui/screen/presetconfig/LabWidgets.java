package etcodehome.freeterraforged.client.gui.screen.presetconfig;

import java.time.Duration;
import java.util.Locale;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The Terrain Lab's own controls: a grid of tabs in one list row, and a filter row with a tick box. */
final class LabWidgets {
   private LabWidgets() {
   }

   /** A line of text of the editor: its English words, unless a language file translates it. */
   static MutableComponent text(String english) {
      String key = english.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
      return Component.translatableWithFallback("gui.freeterraforged.filters." + (key.length() > 60 ? key.substring(0, 60) : key), english);
   }

   static Tooltip tip(String name, String blurb) {
      if ((name == null || name.isBlank()) && blurb == null) {
         return null;
      }
      MutableComponent text = Component.literal(name == null ? "" : name).withStyle(ChatFormatting.GOLD);
      if (blurb != null) {
         text.append(Component.literal((name == null ? "" : "\n") + blurb).withStyle(ChatFormatting.GRAY));
      }
      return Tooltip.create(text);
   }

   /** A part's heading: its name, what it is in a few words, and a line below. */
   static final class Header extends AbstractWidget {
      private final String name;
      private final String what;
      private final String line;

      Header(String name, String what, String line) {
         super(0, 0, 100, 24, Component.literal(name + " " + what + " " + line));
         this.name = name;
         this.what = what;
         this.line = line;
         this.active = false;
         this.setTooltip(tip(name, what + (line.isEmpty() ? "" : "\n" + line)));
      }

      @Override
      protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
         Font font = Minecraft.getInstance().font;
         int x = this.getX(), y = this.getY() + (this.line.isEmpty() ? this.height - 11 : 0);
         g.drawString(font, this.name, x + 1, y, 0xFFFFC83A, false);
         int used = font.width(this.name) + 6;
         g.drawString(font, fit(font, this.what, this.width - used), x + used, y, 0xFFD8D8E0, false);
         if (!this.line.isEmpty()) {
            g.drawString(font, fit(font, this.line, this.width - 2), x + 1, y + 10, 0xFF9A9AA6, false);
         }
         g.fill(x, this.getY() + this.height, x + this.width, this.getY() + this.height + 1, 0xFF5A5040);
      }

      @Override
      protected void updateWidgetNarration(NarrationElementOutput output) {
         this.defaultButtonNarrationText(output);
      }
   }

   /** One preset of the list: what its three parts do is up to the page. box: null where there is nothing to tick. */
   record PresetCell(String name, Boolean box, String tag, String tip, LabPreview.Trial trial, Runnable tick, Runnable load, Runnable delete) {
   }

   /** Presets side by side in one list row: a box to tick, the name, and a cross. */
   static final class PresetRow extends AbstractWidget {
      private static final int BOX = 16, CROSS = 14;
      private final PresetCell[] cells;
      private final int columns;
      private final Consumer<LabPreview.Trial> over;
      private int told = -2;

      PresetRow(PresetCell[] cells, int columns, Consumer<LabPreview.Trial> over) {
         super(0, 0, 100, 24, Component.literal(Arrays.stream(cells).map(PresetCell::name).collect(Collectors.joining(", "))));
         this.cells = cells;
         this.columns = columns;
         this.over = over;
         // the picture beside it comes first
         this.setTooltipDelay(Duration.ofMillis(900));
      }

      private int left(int i) {
         return this.getX() + i * this.width / this.columns;
      }

      /** The cell and its part under the mouse: 4 times the cell, plus 0 the box, 1 the name, 2 the cross; or -1. */
      private int at(double mouseX, double mouseY) {
         for (int i = 0; i < this.cells.length; i++) {
            int x0 = this.left(i), x1 = this.left(i + 1) - 2;
            if (mouseX >= x0 && mouseX < x1) {
               return 4 * i + (this.cells[i].box() != null && mouseX < x0 + BOX ? 0 : mouseX >= x1 - CROSS ? 2 : 1);
            }
         }
         return -1;
      }

      @Override
      protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
         Font font = Minecraft.getInstance().font;
         int over = this.isMouseOver((double)mouseX, (double)mouseY) ? this.at(mouseX, mouseY) : -1;
         if (over != this.told) {
            this.told = over;
            PresetCell c = over < 0 ? null : this.cells[over / 4];
            this.setTooltip(c == null ? null : tip(c.name(), over % 4 == 0 ? (c.box() ? "Ticked: worlds may use it. Click to leave it out." : "Click to let worlds use it.")
               : over % 4 == 2 ? "Delete this preset. (It can be undone.)" : c.tip()));
         }
         if (over >= 0) {
            this.over.accept(this.cells[over / 4].trial());
         }
         int y = this.getY(), h = this.height - 1;
         for (int i = 0; i < this.cells.length; i++) {
            PresetCell c = this.cells[i];
            int x0 = this.left(i), x1 = this.left(i + 1) - 2;
            boolean on = c.box() != null && c.box();
            g.fill(x0, y, x1, y + h, over >= 0 && over / 4 == i ? 0xFF3C3C46 : on ? 0xFF2F3A2A : 0xFF26262C);
            int from = x0 + 4;
            if (c.box() != null) {
               int by = y + (h - 10) / 2;
               g.fill(x0 + 3, by, x0 + 13, by + 10, 0xFF101014);
               g.fill(x0 + 4, by + 1, x0 + 12, by + 9, on ? 0xFF7BC043 : over == 4 * i ? 0xFF5A5A66 : 0xFF3A3A42);
               from = x0 + BOX + 2;
            }
            int end = x1 - CROSS - 2, tag = c.tag().isEmpty() ? 0 : font.width(c.tag()) + 6;
            if (tag > 0 && end - tag - from >= font.width(c.name())) {
               g.fill(end - tag, y + (h - 8) / 2 - 2, end - 1, y + (h - 8) / 2 + 10, 0xFF3A3F52);
               g.drawString(font, c.tag(), end - tag + 3, y + (h - 8) / 2, 0xFFA9B4D8, false);
               end -= tag + 2;
            }
            g.drawString(font, fit(font, c.name(), end - from), from, y + (h - 8) / 2, over == 4 * i + 1 ? 0xFFFFE08A : on || c.box() == null ? 0xFFFFFFFF : 0xFFB0B0B8, false);
            boolean cross = over == 4 * i + 2;
            g.fill(x1 - CROSS, y + (h - 8) / 2 - 2, x1 - 2, y + (h - 8) / 2 + 10, cross ? 0xFF8A3A3A : 0xFF3A2A2E);
            g.drawString(font, "\u2715", x1 - CROSS + 3, y + (h - 8) / 2, cross ? 0xFFFFE0E0 : 0xFFB08A8A, false);
         }
      }

      @Override
      public void onClick(double mouseX, double mouseY) {
         int at = this.at(mouseX, mouseY);
         if (at >= 0) {
            PresetCell c = this.cells[at / 4];
            (at % 4 == 0 ? c.tick() : at % 4 == 2 ? c.delete() : c.load()).run();
         }
      }

      @Override
      protected void updateWidgetNarration(NarrationElementOutput output) {
         this.defaultButtonNarrationText(output);
      }
   }

   private static String fit(Font font, String text, int width) {
      if (font.width(text) <= width) {
         return text;
      }

      return font.plainSubstrByWidth(text, Math.max(0, width - font.width(".."))) + "..";
   }

   /** Cells laid out on one or two lines; a click reports the cell's index. */
   static final class TabGrid extends AbstractWidget {
      private final String[] labels;
      private final boolean[] dots;
      private final int lines;
      private final int selected;
      private final IntConsumer onPick;
      /** What a cell says when the mouse rests on it, or null; one whose text is cut off always tells it whole. */
      private String[] tips;
      private int told = -2;

      TabGrid tips(String[] tips) {
         this.tips = tips;
         return this;
      }

      TabGrid(String[] labels, boolean[] dots, int lines, int selected, IntConsumer onPick) {
         // fourteen pixels a line, so a long list (the looks) stands apart instead of squeezing into one bar
         super(0, 0, 100, Math.max(24, Math.max(1, lines) * 14), Component.literal(String.join(" ", labels)));
         this.labels = labels;
         this.dots = dots;
         this.lines = Math.max(1, lines);
         this.selected = selected;
         this.onPick = onPick;
      }

      private int perLine() {
         return (this.labels.length + this.lines - 1) / this.lines;
      }

      private int cellAt(double mouseX, double mouseY) {
         int per = this.perLine();
         int line = Math.max(0, Math.min(this.lines - 1, (int)((mouseY - (double)this.getY()) * (double)this.lines / (double)Math.max(1, this.height))));
         int col = Math.max(0, Math.min(per - 1, (int)((mouseX - (double)this.getX()) * (double)per / (double)Math.max(1, this.width))));
         int i = line * per + col;
         return i < this.labels.length && !this.labels[i].isEmpty() ? i : -1;
      }

      @Override
      protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
         Font font = Minecraft.getInstance().font;
         int per = this.perLine();
         int lineHeight = this.height / this.lines;
         int hover = this.isMouseOver((double)mouseX, (double)mouseY) ? this.cellAt((double)mouseX, (double)mouseY) : -1;
         if (hover != this.told) {
            this.told = hover;
            boolean cut = hover >= 0 && font.width(this.labels[hover]) > this.width / per - 5;
            String tip = hover >= 0 && this.tips != null && hover < this.tips.length ? this.tips[hover] : null;
            this.setTooltip(tip(cut || tip != null ? this.labels[hover] : null, tip));
         }

         for (int i = 0; i < this.labels.length; i++) {
            if (this.labels[i].isEmpty()) {
               // a place left over at the end of the last line
               continue;
            }
            int line = i / per;
            int col = i % per;
            int x0 = this.getX() + col * this.width / per;
            int x1 = this.getX() + (col + 1) * this.width / per - 1;
            int y0 = this.getY() + line * lineHeight;
            int y1 = y0 + lineHeight - 1;
            boolean on = i == this.selected;
            g.fill(x0, y0, x1, y1, on ? 0xFF5B8C3A : (i == hover ? 0xFF55555F : 0xFF2E2E36));
            g.fill(x0, y1 - 1, x1, y1, on ? 0xFFB6E07A : 0xFF18181C);
            String text = fit(font, this.labels[i], x1 - x0 - 4);
            int color = on ? 0xFFFFFFFF : (this.dots != null && this.dots[i] ? 0xFFFFE08A : 0xFFC8C8D0);
            g.drawString(font, text, x0 + (x1 - x0 - font.width(text)) / 2, y0 + (lineHeight - 8) / 2, color, false);
            if (this.dots != null && this.dots[i] && !on) {
               g.fill(x1 - 4, y0 + 2, x1 - 2, y0 + 4, 0xFFFFC83A);
            }
         }
      }

      @Override
      public void onClick(double mouseX, double mouseY) {
         int i = this.cellAt(mouseX, mouseY);
         if (i >= 0) {
            this.onPick.accept(i);
         }
      }

      @Override
      protected void updateWidgetNarration(NarrationElementOutput output) {
         this.defaultButtonNarrationText(output);
      }
   }

   /** One filter: a tick box that switches it on or off, and its name, which opens or closes its sliders. */
   static final class FilterRow extends AbstractWidget {
      private final String name;
      private final String summary;
      private final boolean on;
      private final boolean open;
      private final Runnable toggle;
      private final Runnable expand;
      /** Moves the filter one place earlier or later in the run order; null when the row has no arrows. */
      private final Runnable up;
      private final Runnable down;
      /** Takes the filter out of the stack altogether; null when the row has no remove button. */
      private final Runnable remove;
      private static final int ARROWS = 34;
      private static final int REMOVE = 16;

      FilterRow(String name, String summary, boolean on, boolean open, Runnable toggle, Runnable expand) {
         this(name, summary, on, open, toggle, expand, null, null, null);
      }

      FilterRow(String name, String summary, boolean on, boolean open, Runnable toggle, Runnable expand, Runnable up, Runnable down) {
         this(name, summary, on, open, toggle, expand, up, down, null);
      }

      FilterRow(String name, String summary, boolean on, boolean open, Runnable toggle, Runnable expand, Runnable up, Runnable down, Runnable remove) {
         super(0, 0, 100, 24, Component.literal(name));
         this.name = name;
         this.summary = summary;
         this.on = on;
         this.open = open;
         this.toggle = toggle;
         this.expand = expand;
         this.up = up;
         this.down = down;
         this.remove = remove;
         this.setTooltip(tip(name, "Click the box to switch it on or off, the name to open its settings."));
      }

      private int removeX() {
         return this.up != null ? this.arrowsX() - 4 - REMOVE : this.getX() + this.width - 16 - REMOVE;
      }

      private int arrowsX() {
         return this.getX() + this.width - 16 - ARROWS;
      }

      @Override
      protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
         Font font = Minecraft.getInstance().font;
         int x = this.getX();
         int y = this.getY();
         int h = this.height;
         boolean hover = this.isMouseOver((double)mouseX, (double)mouseY);
         g.fill(x, y, x + this.width, y + h - 1, this.open ? 0xFF3A4A32 : (hover ? 0xFF3C3C46 : 0xFF26262C));
         int by = y + (h - 12) / 2;
         g.fill(x + 5, by, x + 17, by + 12, 0xFF101014);
         g.fill(x + 6, by + 1, x + 16, by + 11, this.on ? 0xFF7BC043 : 0xFF3A3A42);
         if (this.on) {
            g.drawString(font, "x", x + 8, by + 2, 0xFF102008, false);
         }

         String arrow = this.open ? "v" : ">";
         int arrowsWidth = (this.up != null ? ARROWS + 4 : 0) + (this.remove != null ? REMOVE + 2 : 0);
         if (this.remove != null) {
            // the remove button: takes the filter out (the box beside the name only switches it off for now)
            int rx = this.removeX();
            boolean overRemove = hover && mouseX >= rx && mouseX < rx + REMOVE;
            g.fill(rx, y + 3, rx + REMOVE - 1, y + h - 4, overRemove ? 0xFF8A3A3A : 0xFF4A2E2E);
            g.drawString(font, "\u2715", rx + 4, y + (h - 8) / 2, 0xFFF0D0D0, false);
         }
         if (this.up != null) {
            // the move buttons: up and down in the run order
            int ax = this.arrowsX();
            boolean overUp = hover && mouseX >= ax && mouseX < ax + ARROWS / 2;
            boolean overDown = hover && mouseX >= ax + ARROWS / 2 && mouseX < ax + ARROWS;
            g.fill(ax, y + 3, ax + ARROWS / 2 - 1, y + h - 4, overUp ? 0xFF5A6A8A : 0xFF3A3A48);
            g.fill(ax + ARROWS / 2, y + 3, ax + ARROWS - 1, y + h - 4, overDown ? 0xFF5A6A8A : 0xFF3A3A48);
            g.drawString(font, "\u25B2", ax + 5, y + (h - 8) / 2, 0xFFE0E0E8, false);
            g.drawString(font, "\u25BC", ax + ARROWS / 2 + 5, y + (h - 8) / 2, 0xFFE0E0E8, false);
         }

         int textWidth = this.width - 26 - 14 - arrowsWidth;
         String left = fit(font, this.name, textWidth);
         g.drawString(font, left, x + 24, y + (h - 8) / 2, this.on ? 0xFFFFFFFF : 0xFFB0B0B8, false);
         int used = 24 + font.width(left) + 8;
         if (!this.summary.isEmpty() && this.width - used - 16 - arrowsWidth > 30) {
            String s = fit(font, this.summary, this.width - used - 16 - arrowsWidth);
            g.drawString(font, s, x + this.width - 14 - arrowsWidth - font.width(s), y + (h - 8) / 2, 0xFF8FA87A, false);
         }

         g.drawString(font, arrow, x + this.width - 10, y + (h - 8) / 2, 0xFFC8C8D0, false);
      }

      @Override
      public void onClick(double mouseX, double mouseY) {
         int ax = this.arrowsX();
         if (mouseX < (double)(this.getX() + 22)) {
            this.toggle.run();
         } else if (this.remove != null && mouseX >= (double)this.removeX() && mouseX < (double)(this.removeX() + REMOVE)) {
            this.remove.run();
         } else if (this.up != null && mouseX >= (double)ax && mouseX < (double)(ax + ARROWS)) {
            (mouseX < (double)(ax + ARROWS / 2) ? this.up : this.down).run();
         } else {
            this.expand.run();
         }
      }

      @Override
      protected void updateWidgetNarration(NarrationElementOutput output) {
         this.defaultButtonNarrationText(output);
      }
   }
}
