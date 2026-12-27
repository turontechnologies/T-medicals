package com.turontechnologies.tmedicals.modules.platform.dto;

import java.util.Map;

/** A platform role (§16.8). {@code perms} maps an area to its level; areas left out get 0. */
public record PlatformRoleInput(String name, String description, Map<String, Integer> perms) {}
