package com.turontechnologies.tmedicals.modules.notifications.service;

/** Where a notification leads: the same targets as the dashboard (contract §4.1). {@code id} is null for a screen. */
public record NotificationLink(String type, String id) {

    public static NotificationLink consultation(String id) {
        return new NotificationLink("consultation", id);
    }

    public static NotificationLink pharmacyTask(String id) {
        return new NotificationLink("pharmacyTask", id);
    }

    public static NotificationLink labTask(String id) {
        return new NotificationLink("labTask", id);
    }

    public static NotificationLink bill(String id) {
        return new NotificationLink("bill", id);
    }

    public static NotificationLink inventory() {
        return new NotificationLink("inventory", null);
    }

    public static NotificationLink roster() {
        return new NotificationLink("roster", null);
    }

    /** The page in the web app, for emailed links ({@code routes.ts} in the frontend). */
    String path() {
        return switch (type) {
            case "consultation" -> "/consultation/" + id;
            case "pharmacyTask" -> "/pharmacy/tasks/" + id;
            case "labTask" -> "/laboratory/" + id;
            case "bill" -> "/finance/bills/" + id;
            case "inventory" -> "/pharmacy/inventory";
            case "roster" -> "/roster";
            default -> "/notifications";
        };
    }
}
