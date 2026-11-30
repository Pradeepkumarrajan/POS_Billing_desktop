package com.pos;

import com.pos.db.Database;
import com.pos.dao.UserDao;
import com.pos.ui.LoginFrame;
import com.pos.ui.UITheme;

import javax.swing.*;
import java.awt.*;

public class App {
    public static void main(String[] args) {
        UITheme.install();
        Database.init();
        new UserDao().initializeUsers();
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }
}
