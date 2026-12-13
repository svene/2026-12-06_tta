package org.acme.shop.feature.frontenddemo;

import java.time.LocalDate;

/**
 * What the Frontend demo form submits: a name, a quantity and a date range. Its Receiver checks the input before it
 * builds one; the validation Technique replaces this record with one whose constraints sit on its components.
 */
public record FrontendDemoEntry(String name, int quantity, LocalDate from, LocalDate to) {
}
