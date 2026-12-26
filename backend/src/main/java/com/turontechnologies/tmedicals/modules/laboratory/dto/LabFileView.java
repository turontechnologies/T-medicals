package com.turontechnologies.tmedicals.modules.laboratory.dto;

/** A result file: {@code url} is a signed link that works without a token for 15 minutes. */
public record LabFileView(String id, String name, long size, String contentType, String url) {}
