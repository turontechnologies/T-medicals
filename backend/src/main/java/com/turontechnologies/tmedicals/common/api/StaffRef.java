package com.turontechnologies.tmedicals.common.api;

/** A staff member as other records show them, e.g. the doctor on a consultation. */
public record StaffRef(String id, String name, String title) {}
