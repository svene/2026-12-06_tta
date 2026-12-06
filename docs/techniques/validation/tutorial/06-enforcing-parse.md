# Step 6: Enforcing `parse()`

## Where you are

`FruitDelivery` declares its constraints as annotations, and both its throwing constructor and
`parse()` check them through `validateConstructorParameters` ([step 5](05-bean-validation.md)). The
constructor is marked `@Deprecated` so that developers call `parse()` with untrusted input.

## The problem

Two problems, really.

`@Deprecated` doesn't stop anyone. A Receiver that calls `new FruitDelivery(...)` compiles with a
warning, and in a build with dozens of warnings nobody sees one more. The Receiver then throws on
the first invalid message, which is exactly what [step 2](02-throwing-constructor.md) taught you to
avoid.

And `@Deprecated` says the wrong thing. Nothing about the constructor is going away. Tests use it,
and so does core code that rebuilds a value it has already validated. For them the constructor is
the right call.

So the rule isn't about the constructor. It is about **where the data comes from**:

- **Untrusted input** (anything an inbound adapter receives: a Kafka message, a JSON body, a form
  field) → `parse()`.
- **Trusted data** (tests, core code) → the constructor is fine. It still enforces the same
  constraints, so an invalid instance can't exist; it just reports a violation as an exception.

## The change

Remove `@Deprecated`, and state the rule in the Javadoc:

```java
/**
 * For trusted data only - throws {@link IllegalArgumentException} on a violation.
 * Untrusted input (anything an inbound adapter receives) must go through {@link #parse(String, int)};
 * enforced by {@code ArchitectureTest}.
 */
public FruitDelivery {
    ...
}
```

Then enforce it with an [ArchUnit](https://www.archunit.org/) test: no class in an inbound adapter
may call the constructor of a domain value. The domain values don't need to be listed; they are
recognized by implementing a `Parsed*` interface:

```java
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaConstructorCall;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@Test
void inbound_adapters_construct_domain_values_only_via_parse() {
    DescribedPredicate<JavaConstructorCall> constructsParsedDomainValue = DescribedPredicate.describe(
        "a constructor of a Parsed* domain value",
        call -> implementsParsedInterface(call.getTargetOwner())
    );
    noClasses().that(RESIDE_IN_INBOUND_MODULE)
        .should().callConstructorWhere(constructsParsedDomainValue)
        .because("untrusted input must go through parse(), see validation.md")
        .check(importedClasses);
}

private static boolean implementsParsedInterface(JavaClass javaClass) {
    return javaClass.getAllRawInterfaces().stream()
        .anyMatch(i -> i.getSimpleName().startsWith("Parsed"));
}
```

`parse()` itself calls the constructor too, but `parse()` lives in the core, so the rule doesn't
apply to it.

How do you select "the inbound adapters"? A first version of the rule used class names:
`noClasses().that().haveSimpleNameEndingWith("Receiver")`. That misses a helper class the Receiver
delegates to, which can call the constructor just as well. So match on the module the class
comes from. In a multi-module build where every module has its own `inbound-*` directory, the class
file's location tells you:

```java
private static final Pattern INBOUND_MODULE_PATH = Pattern.compile("/inbound-[^/]+/");

private static final DescribedPredicate<JavaClass> RESIDE_IN_INBOUND_MODULE = DescribedPredicate.describe(
    "reside in an inbound-* module",
    javaClass -> javaClass.getSource()
        .map(source -> INBOUND_MODULE_PATH.matcher(source.getUri().toString()).find())
        .orElse(false)
);
```

If your adapters have their own package (`...adapter.inbound`), `resideInAPackage("..adapter.inbound..")`
is simpler. In the demo they share their packages with the core, which is why it matches on the location.

## What you gained

- **The rule fails the build.** A Receiver calling `new FruitDelivery(...)` is a red test, with
  the reason in the message.
- **The constructor is honest again.** It isn't deprecated; it is the right call for trusted data.
- **New domain values are covered automatically.** Any record implementing a `Parsed*` interface is
  protected, without a list to maintain.

## What is still wrong

Everything so far assumes the Receiver gets a `RawFruitDelivery` at all. What if the message isn't
valid JSON? Or `"quantity"` is `"abc"`? Or the message has no value at all? Those never reach
`parse()`, and as the next step shows, they are worse than an invalid quantity.

---

← [Step 5](05-bean-validation.md) · [Overview](README.md) · [Step 7](07-broken-messages.md) →
