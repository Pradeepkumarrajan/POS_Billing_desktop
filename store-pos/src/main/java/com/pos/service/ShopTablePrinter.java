package com.pos.service;

import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;

import javax.swing.JTable;
import java.awt.*;
import java.awt.print.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Prints report tables with the current shop profile.
 * Column width is scaled horizontally to fit the page. Vertical positions,
 * row heights and shop header remain at normal print size to avoid overlap.
 */
public final class ShopTablePrinter {

    private ShopTablePrinter() {
    }

    public static boolean print(
            Component parent,
            JTable table,
            String title,
            String period
    ) throws PrinterException {

        ShopProfile shop = new ShopProfileDao().get();

        PrinterJob job = PrinterJob.getPrinterJob();
        String shopName = blank(shop.shopName()) ? "Prixo Billing" : shop.shopName();
        job.setJobName(shopName + " - " + title);

        PageFormat page = job.defaultPage();
        page.setOrientation(PageFormat.LANDSCAPE);

        job.setPrintable(new TablePrintable(table, shop, title, period), page);

        if (!job.printDialog()) {
            return false;
        }

        job.print();
        return true;
    }

    private static final class TablePrintable implements Printable {

        private final JTable table;
        private final ShopProfile shop;
        private final String title;
        private final String period;

        private TablePrintable(JTable table, ShopProfile shop, String title, String period) {
            this.table = table;
            this.shop = shop;
            this.title = title;
            this.period = period;
        }

        @Override
        public int print(Graphics graphics, PageFormat pageFormat, int pageIndex) {

            Graphics2D g = (Graphics2D) graphics.create();

            try {
                g.translate(pageFormat.getImageableX(), pageFormat.getImageableY());
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                double pageWidth = pageFormat.getImageableWidth();
                double pageHeight = pageFormat.getImageableHeight();

                Font shopFont = new Font("SansSerif", Font.BOLD, 13);
                Font titleFont = new Font("SansSerif", Font.BOLD, 12);
                Font infoFont = new Font("SansSerif", Font.PLAIN, 9);
                Font tableFont = new Font("SansSerif", Font.PLAIN, 8);
                Font headerFont = new Font("SansSerif", Font.BOLD, 8);

                int y = 0;

                // ---------------- SHOP HEADER ----------------
                List<String> shopLines = new ArrayList<>();
                if (!blank(shop.shopName())) shopLines.add(shop.shopName());
                if (!blank(shop.fullAddress())) shopLines.add(shop.fullAddress());
                if (!blank(shop.contactLine())) shopLines.add(shop.contactLine());
                if (!blank(shop.gstLine())) shopLines.add(shop.gstLine());

                for (int i = 0; i < shopLines.size(); i++) {
                    String line = shopLines.get(i);
                    Font lineFont = (i == 0) ? shopFont : infoFont;
                    g.setFont(lineFont);
                    FontMetrics fm = g.getFontMetrics(lineFont);
                    float x = (float) Math.max(0, (pageWidth - fm.stringWidth(line)) / 2.0);
                    y += fm.getAscent();
                    g.setColor(Color.BLACK);
                    g.drawString(line, x, y);
                    y += fm.getDescent() + (i == 0 ? 3 : 1);
                }

                // ---------------- REPORT TITLE ----------------
                g.setFont(titleFont);
                FontMetrics titleMetrics = g.getFontMetrics(titleFont);
                y += titleMetrics.getAscent() + 5;
                float titleX = (float) Math.max(0,
                        (pageWidth - titleMetrics.stringWidth(title)) / 2.0);
                g.drawString(title, titleX, y);
                y += titleMetrics.getDescent() + 3;

                // ---------------- REPORT PERIOD ----------------
                if (!blank(period)) {
                    String periodText = "Period: " + period;
                    g.setFont(infoFont);
                    FontMetrics infoMetrics = g.getFontMetrics(infoFont);
                    y += infoMetrics.getAscent() + 2;
                    float periodX = (float) Math.max(0,
                            (pageWidth - infoMetrics.stringWidth(periodText)) / 2.0);
                    g.drawString(periodText, periodX, y);
                    y += infoMetrics.getDescent() + 10;
                } else {
                    y += 8;
                }

                int columns = table.getColumnCount();
                if (columns == 0) {
                    return NO_SUCH_PAGE;
                }

                int[] widths = new int[columns];
                int totalWidth = 0;
                for (int c = 0; c < columns; c++) {
                    widths[c] = Math.max(65,
                            table.getColumnModel().getColumn(c).getWidth());
                    totalWidth += widths[c];
                }

                double horizontalScale = Math.min(1.0, pageWidth / totalWidth);

                int headerHeight = 25;
                int rowHeight = 24;
                int footerSpace = 20;
                double availableHeight = pageHeight - y - headerHeight - footerSpace;
                int rowsPerPage = Math.max(1, (int) (availableHeight / rowHeight));

                int startRow = pageIndex * rowsPerPage;
                if (startRow >= table.getRowCount()
                        && !(pageIndex == 0 && table.getRowCount() == 0)) {
                    return NO_SUCH_PAGE;
                }

                int endRow = Math.min(table.getRowCount(), startRow + rowsPerPage);

                // IMPORTANT: Scale only X. Do not scale Y; this prevents the
                // table from jumping upwards and overlapping the shop/period header.
                Graphics2D tableGraphics = (Graphics2D) g.create();
                try {
                    tableGraphics.scale(horizontalScale, 1.0);
                    tableGraphics.setFont(headerFont);
                    tableGraphics.setColor(new Color(232, 238, 245));
                    tableGraphics.fillRect(0, y, totalWidth, headerHeight);
                    tableGraphics.setColor(Color.BLACK);

                    int x = 0;
                    for (int c = 0; c < columns; c++) {
                        String columnName = table.getColumnName(c);
                        tableGraphics.drawString(columnName, x + 5, y + 17);
                        tableGraphics.drawRect(x, y, widths[c], headerHeight);
                        x += widths[c];
                    }

                    y += headerHeight;
                    tableGraphics.setFont(tableFont);

                    for (int r = startRow; r < endRow; r++) {
                        x = 0;
                        for (int c = 0; c < columns; c++) {
                            Object cell = table.getValueAt(r, c);
                            String value = cell == null ? "" : cell.toString();

                            FontMetrics fm = tableGraphics.getFontMetrics(tableFont);
                            int maxTextWidth = Math.max(10, widths[c] - 10);
                            while (!value.isEmpty() && fm.stringWidth(value) > maxTextWidth) {
                                value = value.substring(0, value.length() - 1);
                            }

                            tableGraphics.setColor(Color.BLACK);
                            tableGraphics.drawString(value, x + 5, y + 16);
                            tableGraphics.setColor(new Color(210, 218, 228));
                            tableGraphics.drawRect(x, y, widths[c], rowHeight);
                            x += widths[c];
                        }
                        y += rowHeight;
                    }
                } finally {
                    tableGraphics.dispose();
                }

                // Footer is drawn using the original, unscaled page coordinates.
                g.setFont(infoFont);
                g.setColor(Color.DARK_GRAY);
                String pageText = "Page " + (pageIndex + 1);
                FontMetrics footerMetrics = g.getFontMetrics(infoFont);
                g.drawString(pageText,
                        (float) (pageWidth - footerMetrics.stringWidth(pageText)),
                        (float) (pageHeight - 3));

                return PAGE_EXISTS;

            } finally {
                g.dispose();
            }
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
