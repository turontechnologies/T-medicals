package com.turontechnologies.tmedicals.modules.laboratory.dto;

/** The lab screen's tab counts (contract §8.2). The sidebar badge is {@code readyToStart + processing}. */
public record LabCounts(long pending, long readyToStart, long processing, long completedToday, long history) {}
