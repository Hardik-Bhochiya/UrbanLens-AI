package com.urbanlens.security;

public enum Role {
    CITIZEN("citizen"),
    OFFICER("department_officer"),
    CMO("municipal_admin"),
    ADMIN("admin");

    private final String databaseCode;

    Role(String databaseCode) {
        this.databaseCode = databaseCode;
    }

    public String databaseCode() {
        return databaseCode;
    }
}
