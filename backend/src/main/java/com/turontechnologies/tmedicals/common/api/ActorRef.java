package com.turontechnologies.tmedicals.common.api;

/** Who did something, copied at the time so later renames don't rewrite history. */
public record ActorRef(String id, String name, String role) {

    public static final ActorRef SYSTEM = new ActorRef("system", "System", "");
}
