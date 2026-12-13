package com.pos.security;

/**
 * Developer helper (not used by the shop).
 *
 * Make your own built-in developer password hash:
 *   java -cp store-pos-0.2.0.jar com.pos.security.AmcTool "YourNewDevPassword"
 * then paste the printed values into DEFAULT_DEV_SALT / DEFAULT_DEV_HASH in AmcService.java.
 */
public final class AmcTool {
    private AmcTool() {
    }

    public static void main(String[] args) {
        if (args.length != 1 || args[0].length() < 8) {
            System.out.println("Usage: AmcTool <developer-password (min 8 chars)>");
            return;
        }
        PasswordUtil.PasswordHash h = PasswordUtil.hash(args[0].toCharArray());
        System.out.println("DEFAULT_DEV_SALT = \"" + h.salt() + "\";");
        System.out.println("DEFAULT_DEV_HASH = \"" + h.hash() + "\";");
    }
}
