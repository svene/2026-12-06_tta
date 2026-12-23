package org.acme.shop.cross.table;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * The Wire type of a {@link TableState}: {@code guest} and
 * {@code persons} are left out of the JSON while the table is free.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@RegisterForReflection
public record TableJson(int number, int seats, boolean occupied, String guest, Integer persons) {

    static TableJson of(TableState state) {
        return new TableJson(state.table().number(), state.table().seats(), state.occupied(), state.guest(),
            state.occupied() ? state.persons() : null);
    }
}
