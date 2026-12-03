/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.pos.dao;

import com.pos.db.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 *
 * @author user
 */
public class ReturnDao {
    public String findGroupIdByCode(String groupCode) throws SQLException {

    String sql = """
        SELECT id
        FROM ledger_group
        WHERE code = ?
          AND active = 1
    """;

    try (Connection c = Database.get();
         PreparedStatement ps = c.prepareStatement(sql)) {

        ps.setString(1, groupCode);

        try (ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getString("id");
            }
        }
    }

    throw new SQLException("Ledger group not found: " + groupCode);
}
    
}
