package org.acme.shop.cross.contract;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Layer 5 of the Contract test: every operation x documented status was exercised, and nothing undocumented was seen.
 * Runs after every other test class ({@code junit-platform.properties}); alone it fails, because nothing was seen.
 */
@QuarkusTest
@Order(Integer.MAX_VALUE)
class ContractCoverageTest {

    @Test
    void everyDocumentedResponseWasExercised() {
        for (Contract contract : Contract.ALL) {
            Set<String> missing = new TreeSet<>(contract.documented());
            missing.removeAll(contract.seen);
            assertThat(missing).as("documented in %s.yaml, but no test produced them", contract.module).isEmpty();
        }
    }

    @Test
    void nothingUndocumentedWasSeen() {
        assertThat(Contract.UNDOCUMENTED).as("exchanges no spec documents (mark a test that does this on purpose @InvalidInput)").isEmpty();
    }
}
