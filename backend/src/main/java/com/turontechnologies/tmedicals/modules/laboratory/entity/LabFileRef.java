package com.turontechnologies.tmedicals.modules.laboratory.entity;

/** A result file kept in {@code lab_file}. The response swaps this for a short-lived link. */
public record LabFileRef(String id, String name, long size, String contentType) {}
