package com.turontechnologies.tmedicals.modules.laboratory.dto;

import jakarta.validation.constraints.Size;

/** "Can't do test" (contract §8.6). {@code resolution} is {@code refund} (default) or {@code credit}. */
public record CancelTestInput(@Size(max = 500) String reason, String resolution) {}
