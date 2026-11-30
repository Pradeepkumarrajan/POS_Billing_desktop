package com.pos.ui;

import com.pos.dao.*;
import com.pos.dao.SupplierDao.Supplier;
import com.pos.dao.PurchaseDao.*;
import com.pos.model.Product;
import com.pos.security.UserSession;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.util.*;
import java.util.List;

public class PurchaseManagementFrame extends JFrame {
    private final SupplierDao supplierDao=new SupplierDao(); private final PurchaseDao purchaseDao=new PurchaseDao();
    private final DefaultTableModel model=new DefaultTableModel(new Object[]{"PO Number","Supplier","Status","Amount (₹)","Created"},0){public boolean isCellEditable(int r,int c){return false;}};
    private final JTable table=new JTable(model); private final JLabel status=new JLabel(" ");
    private final Color navy=new Color(18,29,48),teal=new Color(16,150,145);
    public PurchaseManagementFrame(){super("SmartPOS | Purchase Management");
        if(UserSession.current()==null || !UserSession.current().isAdmin()) { JOptionPane.showMessageDialog(null,"Only Admin can access Purchase Management.","Access denied",JOptionPane.WARNING_MESSAGE); dispose(); return; }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);setSize(1080,680);setLocationRelativeTo(null);setLayout(new BorderLayout(16,16));((JComponent)getContentPane()).setBorder(new EmptyBorder(22,24,18,24));
        JLabel title=new JLabel("Purchase Management");title.setFont(new Font("Segoe UI",Font.BOLD,26));title.setForeground(navy);
        JLabel sub=new JLabel("Manage suppliers, create purchase orders and receive stock");sub.setForeground(new Color(105,118,135));
        JPanel head=new JPanel();head.setOpaque(false);head.setLayout(new BoxLayout(head,BoxLayout.Y_AXIS));head.add(title);head.add(Box.createVerticalStrut(5));head.add(sub);
        JButton addSupplier=button("+ Manage Supplier",navy),newPo=button("+ New Purchase Order",teal),receive=button("Create GRN / Receive",new Color(50,120,85)),history=button("GRN History",new Color(90,105,125)),refresh=button("Refresh",new Color(90,105,125));
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));actions.setOpaque(false);actions.add(addSupplier);actions.add(newPo);actions.add(receive);actions.add(history);actions.add(refresh);
        JPanel north=new JPanel(new BorderLayout(10,14));north.setOpaque(false);north.add(head,BorderLayout.WEST);north.add(actions,BorderLayout.EAST);add(north,BorderLayout.NORTH);
        table.setRowHeight(34);table.setFont(new Font("Segoe UI",Font.PLAIN,14));table.getTableHeader().setFont(new Font("Segoe UI",Font.BOLD,13));table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);table.setFillsViewportHeight(true);
        JScrollPane scroll=new JScrollPane(table);scroll.setBorder(BorderFactory.createLineBorder(new Color(225,230,237)));add(scroll,BorderLayout.CENTER);
        status.setForeground(new Color(95,110,125));add(status,BorderLayout.SOUTH);
        addSupplier.addActionListener(e -> {
    new SupplierFrame().setVisible(true);
});newPo.addActionListener(e->newPurchaseOrder());receive.addActionListener(e->receiveSelected());history.addActionListener(e->showGrnHistory());refresh.addActionListener(e->load());load();
    }
    private JButton button(String text,Color color){JButton b=new JButton(text);b.setBackground(color);b.setForeground(Color.WHITE);b.setFont(new Font("Segoe UI",Font.BOLD,13));b.setFocusPainted(false);b.setBorder(new EmptyBorder(10,15,10,15));return b;}
    private void load(){model.setRowCount(0);for(OrderRow o:purchaseDao.all())model.addRow(new Object[]{o.poNo(),o.supplier(),o.status(),new BigDecimal(o.total()).setScale(2,java.math.RoundingMode.HALF_UP),new java.text.SimpleDateFormat("dd-MMM-yyyy HH:mm").format(new Date(o.createdAt()))});status.setText("Purchase orders: "+model.getRowCount());}
    private void addSupplier(){JTextField name=new JTextField(),phone=new JTextField(),email=new JTextField(),gstin=new JTextField();JTextArea address=new JTextArea(3,20);JPanel p=new JPanel(new GridLayout(0,2,8,8));p.add(new JLabel("Supplier name *"));p.add(name);p.add(new JLabel("Phone"));p.add(phone);p.add(new JLabel("Email"));p.add(email);p.add(new JLabel("GSTIN"));p.add(gstin);p.add(new JLabel("Address"));p.add(new JScrollPane(address));
        if(JOptionPane.showConfirmDialog(this,p,"Add Supplier",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)!=JOptionPane.OK_OPTION)return;
        if(name.getText().isBlank()){message("Supplier name is required",true);return;}try{supplierDao.insert(name.getText(),phone.getText(),email.getText(),address.getText(),gstin.getText());message("Supplier created successfully",false);}catch(SQLException ex){message("Could not save supplier: "+ex.getMessage(),true);}}
    private void newPurchaseOrder(){List<Supplier> suppliers=supplierDao.all();if(suppliers.isEmpty()){message("Create a supplier first",true);return;}List<Product> products=new ProductDao().all();if(products.isEmpty()){message("Create products first",true);return;}
        JComboBox<Supplier> supplier=new JComboBox<>(suppliers.toArray(Supplier[]::new));JComboBox<Product> product=new JComboBox<>(products.toArray(Product[]::new));JTextField qty=new JTextField("1"),cost=new JTextField("0.00");JTextArea notes=new JTextArea(2,25);
        DefaultTableModel lines=new DefaultTableModel(new Object[]{"Product","Qty","Unit Cost","Line Total"},0){public boolean isCellEditable(int r,int c){return false;}};JTable lineTable=new JTable(lines);List<Line> data=new ArrayList<>();
        JButton add=button("Add Item",teal);add.addActionListener(e->{try{Product pr=(Product)product.getSelectedItem();BigDecimal q=new BigDecimal(qty.getText().trim()),c=new BigDecimal(cost.getText().trim());if(pr==null||q.signum()<=0||c.signum()<0)throw new IllegalArgumentException();data.add(new Line(pr.id(),pr.name(),q,c));lines.addRow(new Object[]{pr.name(),q,c,q.multiply(c)});qty.setText("1");}catch(Exception ex){JOptionPane.showMessageDialog(this,"Enter a valid positive quantity and non-negative cost.");}});
        JPanel entry=new JPanel(new GridLayout(0,2,7,7));entry.add(new JLabel("Supplier"));entry.add(supplier);entry.add(new JLabel("Product"));entry.add(product);entry.add(new JLabel("Quantity"));entry.add(qty);entry.add(new JLabel("Purchase rate"));entry.add(cost);entry.add(new JLabel(""));entry.add(add);entry.add(new JLabel("Notes"));entry.add(new JScrollPane(notes));
        JPanel body=new JPanel(new BorderLayout(8,8));body.add(entry,BorderLayout.NORTH);body.add(new JScrollPane(lineTable),BorderLayout.CENTER);body.setPreferredSize(new Dimension(650,430));
        if(JOptionPane.showConfirmDialog(this,body,"Create Purchase Order",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)!=JOptionPane.OK_OPTION)return;
        try{if(data.isEmpty())throw new IllegalArgumentException("Add at least one item");String po=purchaseDao.createDraft(((Supplier)supplier.getSelectedItem()).id(),data,notes.getText(),UserSession.current().username());load();message("Purchase order created: "+po+" (DRAFT). Receive it after goods arrive.",false);}catch(Exception ex){message("Could not create purchase order: "+ex.getMessage(),true);}}
    private String selectedOrderId() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        String poNo = String.valueOf(model.getValueAt(row, 0));
        for (OrderRow order : purchaseDao.all()) if (order.poNo().equals(poNo)) return order.id();
        return null;
    }

    private void receiveSelected() {
        int row = table.getSelectedRow();
        if (row < 0) { message("Select a purchase order first", true); return; }
        String state = String.valueOf(model.getValueAt(row, 2));
        if (!"DRAFT".equals(state) && !"PARTIALLY_RECEIVED".equals(state)) {
            message("This purchase order has no pending quantity", true); return;
        }
        String orderId = selectedOrderId();
        if (orderId == null) { message("Purchase order not found; refresh and retry", true); return; }
        try {
            List<ReceiptLine> receiptLines = purchaseDao.linesForReceipt(orderId);
            if (receiptLines.isEmpty()) { message("Purchase order has no items", true); return; }

            JTextField invoiceNo = new JTextField();
            JTextField invoiceDate = new JTextField(java.time.LocalDate.now().toString());
            JTextArea notes = new JTextArea(2, 25);
            DefaultTableModel receiveModel = new DefaultTableModel(
                    new Object[]{"Product", "Ordered", "Received", "Pending", "Receive Now"}, 0) {
                @Override public boolean isCellEditable(int r, int c) { return c == 4; }
            };
            for (ReceiptLine line : receiptLines) {
                receiveModel.addRow(new Object[]{line.productName(), line.orderedQty(), line.receivedQty(),
                        line.remainingQty(), line.remainingQty()});
            }
            JTable receiveTable = new JTable(receiveModel);
            receiveTable.setRowHeight(28);
            receiveTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
            JPanel details = new JPanel(new GridLayout(0, 2, 8, 7));
            details.add(new JLabel("Supplier invoice no.")); details.add(invoiceNo);
            details.add(new JLabel("Invoice date (yyyy-MM-dd)")); details.add(invoiceDate);
            details.add(new JLabel("GRN notes")); details.add(new JScrollPane(notes));
            JPanel body = new JPanel(new BorderLayout(8, 10));
            body.add(details, BorderLayout.NORTH);
            body.add(new JScrollPane(receiveTable), BorderLayout.CENTER);
            body.setPreferredSize(new Dimension(760, 430));
            body.setBorder(new EmptyBorder(8, 8, 8, 8));
            if (JOptionPane.showConfirmDialog(this, body, "Goods Receipt Note – Enter received quantities",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
            if (receiveTable.isEditing() && !receiveTable.getCellEditor().stopCellEditing()) {
                message("Please finish editing the received quantity", true);
                return;
            }

            Map<String, BigDecimal> quantities = new LinkedHashMap<>();
            for (int i = 0; i < receiptLines.size(); i++) {
                Object value = receiveModel.getValueAt(i, 4);
                BigDecimal qty = new BigDecimal(String.valueOf(value).trim());
                quantities.put(receiptLines.get(i).poItemId(), qty);
            }
            String grnNo = purchaseDao.createReceipt(orderId, invoiceNo.getText(), invoiceDate.getText().trim(),
                    notes.getText(), UserSession.current().username(), quantities);
            load();
            message("GRN " + grnNo + " saved. Received quantities added to stock.", false);
        } catch (NumberFormatException ex) {
            message("Receive Now quantities must be valid numbers", true);
        } catch (Exception ex) {
            message("GRN could not be saved: " + ex.getMessage(), true);
        }
    }

    private void showGrnHistory() {
        String orderId = selectedOrderId();
        if (orderId == null) { message("Select a purchase order first", true); return; }
        List<GrnSummary> receipts = purchaseDao.receiptsForOrder(orderId);
        if (receipts.isEmpty()) { message("No GRN has been created for this purchase order yet", false); return; }
        DefaultTableModel historyModel = new DefaultTableModel(
                new Object[]{"GRN No", "Supplier Invoice", "Invoice Date", "Received By", "GRN Total (₹)"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (GrnSummary grn : receipts) historyModel.addRow(new Object[]{grn.grnNo(),
                grn.supplierInvoiceNo() == null ? "-" : grn.supplierInvoiceNo(), grn.supplierInvoiceDate(),
                grn.receivedBy(), new BigDecimal(grn.total()).setScale(2, java.math.RoundingMode.HALF_UP)});
        JTable historyTable = new JTable(historyModel);
        historyTable.setRowHeight(27);
        historyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyTable.setPreferredScrollableViewportSize(new Dimension(650, 220));
        historyTable.setRowSelectionInterval(0, 0);
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.add(new JScrollPane(historyTable), BorderLayout.CENTER);
        JLabel hint = new JLabel("Select a GRN and choose View Items to inspect the received products.");
        hint.setForeground(new Color(100, 110, 125)); panel.add(hint, BorderLayout.SOUTH);
        Object[] options = {"View Items", "Close"};
        while (JOptionPane.showOptionDialog(this, panel, "GRN History", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]) == 0) {
            int selected = historyTable.getSelectedRow();
            if (selected < 0) { message("Select a GRN", true); continue; }
            GrnSummary grn = receipts.get(historyTable.convertRowIndexToModel(selected));
            List<GrnItem> items = purchaseDao.receiptItems(grn.id());
            StringBuilder text = new StringBuilder("GRN: ").append(grn.grnNo()).append("\n\n");
            for (GrnItem item : items) text.append(item.productName()).append("  |  Qty: ")
                    .append(item.qty().stripTrailingZeros().toPlainString()).append("  |  Rate: ₹")
                    .append(item.unitCost().toPlainString()).append("  |  Total: ₹")
                    .append(item.total().toPlainString()).append("\n");
            JOptionPane.showMessageDialog(this, text.toString(), "GRN Items", JOptionPane.INFORMATION_MESSAGE);
        }
    }
    private void message(String text,boolean error){status.setText(text);status.setForeground(error?new Color(190,55,55):new Color(35,125,85));}
}
