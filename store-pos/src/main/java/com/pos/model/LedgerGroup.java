/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package com.pos.model;

public class LedgerGroup {

    private String id;
    private String code;
    private String name;
    private String nature;

    public LedgerGroup(String id, String code, String name, String nature) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.nature = nature;
    }

    public String getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getNature() { return nature; }

    @Override
    public String toString() {
        return name;
    }
}

