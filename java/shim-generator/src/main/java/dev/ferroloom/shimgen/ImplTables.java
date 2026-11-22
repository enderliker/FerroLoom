package dev.ferroloom.shimgen;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Rows that say how a shim member behaves: its own implementation, or nothing (throws). */
public final class ImplTables {
    public record Impl(String owner, String method) {}

    private final Map<String, Impl> methods;
    private final Map<String, Impl> staticFields;
    private final Set<String> constructible;

    private ImplTables(Map<String, Impl> methods, Map<String, Impl> staticFields, Set<String> constructible) {
        this.methods = methods;
        this.staticFields = staticFields;
        this.constructible = constructible;
    }

    public static ImplTables empty() {
        return new ImplTables(Map.of(), Map.of(), Set.of());
    }

    public static ImplTables of(Map<String, Impl> methods) {
        return new ImplTables(Map.copyOf(methods), Map.of(), Set.of());
    }

    public static ImplTables constructible(String... classes) {
        return new ImplTables(Map.of(), Map.of(), Set.of(classes));
    }

    public static ImplTables staticFields(Map<String, Impl> fields) {
        return new ImplTables(Map.of(), Map.copyOf(fields), Set.of());
    }

    public ImplTables withConstructible(Set<String> classes) {
        Set<String> merged = new HashSet<>(constructible);
        merged.addAll(classes);
        return new ImplTables(methods, staticFields, Collections.unmodifiableSet(merged));
    }

    public ImplTables withStaticFields(Map<String, Impl> fields) {
        Map<String, Impl> merged = new java.util.HashMap<>(staticFields);
        merged.putAll(fields);
        return new ImplTables(methods, Map.copyOf(merged), constructible);
    }

    public Impl get(String key) {
        return methods.get(key);
    }

    /** The {@code class#FIELD} row that initialises a static field in {@code <clinit>}. */
    public Impl staticField(String key) {
        return staticFields.get(key);
    }

    public boolean isConstructible(String internalName) {
        return constructible.contains(internalName);
    }

    public Map<String, Impl> methods() {
        return methods;
    }

    public Map<String, Impl> staticFields() {
        return staticFields;
    }

    public static ImplTables load(Path implDir) {
        return ImplTableJson.load(implDir);
    }
}
