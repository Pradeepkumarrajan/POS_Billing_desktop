package com.pos.ui;

import com.pos.dao.InvoiceReportDao;
import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;
import com.pos.service.ShopTablePrinter;
import com.pos.dao.InvoiceReportDao.InvoiceRow;
import com.pos.dao.InvoiceReportDao.Summary;
import java.awt.print.PageFormat;
import java.awt.print.PrinterJob;
import java.awt.print.PrinterException;
import java.text.MessageFormat;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import static javax.swing.WindowConstants.DISPOSE_ON_CLOSE;

public class InvoiceReportFrame extends JFrame {
    private final InvoiceReportDao dao = new InvoiceReportDao();
    private final JTextField fromField = new JTextField(10), toField = new JTextField(10);
    private final JTextField invoiceField = new JTextField(14), cashierField = new JTextField(12);
    private final JComboBox<String> statusBox = new JComboBox<>(new String[]{"ALL","PAID","PARTIAL","UNPAID"});
    private final JLabel countValue = new JLabel("0"), salesValue = new JLabel("₹ 0.00"),
            paidValue = new JLabel("₹ 0.00"), balanceValue = new JLabel("₹ 0.00");
    private final DefaultTableModel model = new DefaultTableModel(
        new Object[]{"Invoice No","Date & Time","Cashier","Subtotal","Discount","Tax","Total","Paid","Balance","Payment","Status"},0) {
        @Override public boolean isCellEditable(int r,int c){return false;}
    };
    private final JTable table = new JTable(model);
    private List<InvoiceRow> currentRows = List.of();

    public InvoiceReportFrame() {
        super("SmartPOS | Invoice Reports");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1250,790); setMinimumSize(new Dimension(1050,680)); setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout());
        add(buildTop(),BorderLayout.NORTH);
        add(buildTable(),BorderLayout.CENTER);
        add(buildBottom(),BorderLayout.SOUTH);
        setToday(); loadReport();
    }

    private JPanel buildTop() {
        JPanel top=new JPanel(); top.setBackground(UITheme.CANVAS);
        top.setLayout(new BoxLayout(top,BoxLayout.Y_AXIS)); top.setBorder(new EmptyBorder(22,24,12,24));
        top.add(UITheme.pageHeader("Invoice Reports","Review sales invoices, payment collection and outstanding balances"));
        top.add(Box.createVerticalStrut(16));
        JPanel filters=card(new FlowLayout(FlowLayout.LEFT,10,9));
        filters.add(label("From")); filters.add(fromField);
        filters.add(label("To")); filters.add(toField);
        filters.add(label("Invoice No")); filters.add(invoiceField);
        filters.add(label("Cashier")); filters.add(cashierField);
        filters.add(label("Payment")); filters.add(statusBox);
        JButton search=new JButton("Search"); UITheme.stylePrimary(search); search.addActionListener(e->loadReport());
        JButton reset=new JButton("Reset"); UITheme.styleSecondary(reset); reset.addActionListener(e->{setToday();invoiceField.setText("");cashierField.setText("");statusBox.setSelectedItem("ALL");loadReport();});
        filters.add(search);filters.add(reset); top.add(filters);
        top.add(Box.createVerticalStrut(12));
        JPanel metrics=new JPanel(new GridLayout(1,4,12,0));metrics.setOpaque(false);
        metrics.add(metric("Invoices",countValue,"Filtered invoice count",UITheme.TEAL));
        metrics.add(metric("Sales Total",salesValue,"Invoice grand total",new Color(59,111,190)));
        metrics.add(metric("Amount Collected",paidValue,"Payments recorded",UITheme.SUCCESS));
        metrics.add(metric("Outstanding",balanceValue,"Balance pending",UITheme.WARNING));
        top.add(metrics);return top;
    }
    private JPanel buildTable() {
        JPanel p=new JPanel(new BorderLayout());p.setBackground(UITheme.CANVAS);p.setBorder(new EmptyBorder(0,24,10,24));
        UITheme.styleTable(table); table.setAutoCreateRowSorter(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(125);
        table.getColumnModel().getColumn(1).setPreferredWidth(145);
        table.getColumnModel().getColumn(2).setPreferredWidth(110);
        for(int i=3;i<=8;i++)table.getColumnModel().getColumn(i).setPreferredWidth(95);
        table.getColumnModel().getColumn(9).setPreferredWidth(110);
        table.getColumnModel().getColumn(10).setPreferredWidth(95);
        JScrollPane sp=new JScrollPane(table);sp.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));p.add(sp);return p;
    }
    private JPanel buildBottom(){
        JPanel p=new JPanel(new FlowLayout(FlowLayout.RIGHT));p.setBackground(UITheme.CANVAS);p.setBorder(new EmptyBorder(4,20,16,20));
        JButton view=new JButton("View Invoice Details");UITheme.styleSecondary(view);
        view.addActionListener(e->viewSelected());p.add(view);
        JButton print=new JButton("Print Report");UITheme.stylePrimary(print);
        print.addActionListener(e->printTable());p.add(print);return p;
    }
    private JPanel card(LayoutManager layout){JPanel p=new JPanel(layout);p.setBackground(Color.WHITE);p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UITheme.BORDER),new EmptyBorder(8,10,8,10)));return p;}
    private JLabel label(String s){JLabel l=new JLabel(s);l.setForeground(UITheme.MUTED);l.setFont(l.getFont().deriveFont(Font.BOLD,12f));return l;}
    private JPanel metric(String title,JLabel value,String note,Color accent){
        JPanel p=card(new BorderLayout(6,4));p.setBorder(new EmptyBorder(14,15,12,15));
        JPanel txt=new JPanel();txt.setOpaque(false);txt.setLayout(new BoxLayout(txt,BoxLayout.Y_AXIS));
        JLabel t=label(title);value.setForeground(UITheme.TEXT);value.setFont(value.getFont().deriveFont(Font.BOLD,23f));
        JLabel n=new JLabel(note);n.setForeground(UITheme.MUTED);n.setFont(n.getFont().deriveFont(11f));
        txt.add(t);txt.add(Box.createVerticalStrut(8));txt.add(value);txt.add(Box.createVerticalStrut(3));txt.add(n);
        p.add(txt);p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,3,0,0,accent),new EmptyBorder(14,15,12,15)));return p;
    }
    private void setToday(){String today=LocalDate.now().toString();fromField.setText(today);toField.setText(today);}
    private void loadReport(){
        try{
            LocalDate from=LocalDate.parse(fromField.getText().trim()),to=LocalDate.parse(toField.getText().trim());
            if(to.isBefore(from)){JOptionPane.showMessageDialog(this,"To date must be on or after From date.");return;}
            currentRows=dao.search(from,to,invoiceField.getText().trim(),cashierField.getText().trim(),(String)statusBox.getSelectedItem());
            model.setRowCount(0);DateTimeFormatter dt=DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
            for(InvoiceRow r:currentRows){
                model.addRow(new Object[]{r.invoiceNo(),Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(dt),
                    r.cashier(),money(r.subtotal()),money(r.discount()),money(r.tax()),money(r.grandTotal()),money(r.paid()),money(r.balance()),r.paymentModes(),r.status()});
            }
            Summary s=dao.summarize(currentRows);countValue.setText(String.valueOf(s.count()));salesValue.setText(money(s.sales()));paidValue.setText(money(s.paid()));balanceValue.setText(money(s.balance()));
        }catch(Exception ex){JOptionPane.showMessageDialog(this,"Invalid date. Use yyyy-MM-dd.\n"+ex.getMessage(),"Report",JOptionPane.WARNING_MESSAGE);}
    }
    private String money(java.math.BigDecimal n){return "₹ "+n.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString();}
    private void viewSelected(){
        int row=table.getSelectedRow();if(row<0){JOptionPane.showMessageDialog(this,"Select an invoice first.");return;}
        InvoiceRow r=currentRows.get(table.convertRowIndexToModel(row));
        String msg="Invoice: "+r.invoiceNo()+"\nCashier: "+r.cashier()+"\nSubtotal: "+money(r.subtotal())+"\nDiscount: "+money(r.discount())+
            "\nTax: "+money(r.tax())+"\nGrand Total: "+money(r.grandTotal())+"\nPaid: "+money(r.paid())+"\nBalance: "+money(r.balance())+"\nStatus: "+r.status();
        JOptionPane.showMessageDialog(this,msg,"Invoice Details",JOptionPane.INFORMATION_MESSAGE);
    }
  private void printTable() {

    try {
        PrinterJob job = PrinterJob.getPrinterJob();

        PageFormat pageFormat = job.defaultPage();
        pageFormat.setOrientation(PageFormat.PORTRAIT);

        job.setPrintable(
                table.getPrintable(
                        JTable.PrintMode.FIT_WIDTH,
                        new MessageFormat("SmartPOS - Invoice Report"),
                        new MessageFormat("Page {0}")
                ),
                pageFormat
        );

        if (job.printDialog()) {
            job.print();
        }

    } catch (PrinterException ex) {
        JOptionPane.showMessageDialog(
                this,
                "Unable to print report: " + ex.getMessage(),
                "Print Error",
                JOptionPane.ERROR_MESSAGE
        );
    }
}
}
