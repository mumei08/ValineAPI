package com.kaede.ValineAPI.internal.pipe;

import java.util.Locale;

enum PipeMode {
    NORMAL, PUSH, PULL, NONE;

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    PipeMode next() {
        return switch (this) {
            case NORMAL -> PUSH;
            case PUSH -> PULL;
            case PULL -> NONE;
            case NONE -> NORMAL;
        };
    }

    static PipeMode read(String id) {
        return switch (id) {
            case "push" -> PUSH;
            case "pull" -> PULL;
            case "none" -> NONE;
            default -> NORMAL;
        };
    }

    boolean delivers() {
        return this == NORMAL || this == PUSH;
    }
}
