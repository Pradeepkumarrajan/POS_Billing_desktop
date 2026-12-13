
package com.pos.model;

/** Business identity used by receipts, invoices, challans and reports. */
public record ShopProfile(
        String shopName,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String pinCode,
        String phone,
        String email,
        String gstin,
        String stateCode,
        String footerMessage,
        String businessType
) {

    // Backward-compatible constructor for existing code.
    public ShopProfile(
            String shopName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String phone,
            String email,
            String gstin,
            String stateCode,
            String footerMessage
    ) {
        this(
                shopName, addressLine1, addressLine2, city, state,
                pinCode, phone, email, gstin, stateCode,
                footerMessage, "GENERAL_RETAIL"
        );
    }

    public static ShopProfile empty() {
        return new ShopProfile(
                "", "", "", "", "", "",
                "", "", "", "",
                "Thank you for your business!",
                "GENERAL_RETAIL"
        );
    }

    public String fullAddress() {
        return String.join(", ", java.util.List.of(
                safe(addressLine1),
                safe(addressLine2),
                safe(city),
                safe(state),
                safe(pinCode)
        ).stream().filter(s -> !s.isBlank()).toList());
    }

    public String contactLine() {
        java.util.List<String> values = new java.util.ArrayList<>();

        if (!safe(phone).isBlank()) {
            values.add("Phone: " + phone.trim());
        }

        if (!safe(email).isBlank()) {
            values.add("Email: " + email.trim());
        }

        return String.join(" | ", values);
    }

    public String gstLine() {
        java.util.List<String> values = new java.util.ArrayList<>();

        if (!safe(gstin).isBlank()) {
            values.add("GSTIN: " + gstin.trim());
        }

        if (!safe(stateCode).isBlank()) {
            values.add("State Code: " + stateCode.trim());
        }

        return String.join(" | ", values);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
