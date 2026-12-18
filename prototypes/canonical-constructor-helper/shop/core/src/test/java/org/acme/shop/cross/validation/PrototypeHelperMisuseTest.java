package org.acme.shop.cross.validation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.Test;

/** PROTOTYPE tta#58: prints what a misuse of the helper looks like. Not a real test. */
class PrototypeHelperMisuseTest {
    record NoText(@NotBlank String a, @Positive int b) {}
    record R(@NotBlank String a, @Positive int b) {}

    @Test
    void misuse() {
        show("valid", () -> ConstructorValidation.validate(R.class, "x", 3));
        show("swapped args", () -> ConstructorValidation.validate(R.class, 3, "x"));
        show("too few args", () -> ConstructorValidation.validate(R.class, "x"));
        show("null for int", () -> ConstructorValidation.validate(R.class, "x", null));
        show("no text constructor", () -> ConstructorValidation.validateText(NoText.class, "x", "1"));
        show("not a record (raw)", () -> { @SuppressWarnings({"unchecked","rawtypes"}) Class c = String.class; ConstructorValidation.validate(c, "x"); });
    }

    private static void show(String what, java.util.function.Supplier<?> r) {
        try { System.out.println("PROTO " + what + ": " + r.get()); }
        catch (Throwable t) { System.out.println("PROTO " + what + ": " + t + (t.getCause() != null ? " / cause " + t.getCause() : "")); }
    }
    private static void show(String what, Runnable r) { show(what, () -> { r.run(); return "ok"; }); }
}
