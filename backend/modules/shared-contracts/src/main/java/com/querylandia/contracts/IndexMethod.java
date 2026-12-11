package com.querylandia.contracts;

/** Index access methods supported by the QueryLandIA sandbox. */
public enum IndexMethod {
    BTREE("btree"),
    HASH("hash");

    private final String pgMethod;

    IndexMethod(String pgMethod) {
        this.pgMethod = pgMethod;
    }

    public String pgMethod() {
        return pgMethod;
    }
}
