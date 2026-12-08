package edu.csc311.utdsports.common;

/** Terminal colors so the demo video is easy to follow. Set the NO_COLOR variable to turn them off. */
public final class Ansi {

    private static final boolean ENABLED = System.getenv("NO_COLOR") == null;

    private Ansi() {
    }

    public static String red(String text) {
        return wrap("31;1", text);
    }

    public static String green(String text) {
        return wrap("32;1", text);
    }

    public static String yellow(String text) {
        return wrap("33;1", text);
    }

    public static String cyan(String text) {
        return wrap("36", text);
    }

    private static String wrap(String code, String text) {
        return ENABLED ? "\u001B[" + code + "m" + text + "\u001B[0m" : text;
    }
}
