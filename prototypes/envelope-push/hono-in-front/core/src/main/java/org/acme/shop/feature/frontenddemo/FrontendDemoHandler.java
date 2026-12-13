package org.acme.shop.feature.frontenddemo;

import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.Set;

/**
 * The Frontend demo page's use case: it shows how a form's errors reach the browser, and stores nothing. Its public
 * methods are its inbound port.
 */
@ApplicationScoped
public class FrontendDemoHandler {

    private static final Logger LOG = Logger.getLogger(FrontendDemoHandler.class);

    /** Stands in for the current state a real Business rule would read through an SPI. */
    private static final Set<String> NAMES_IN_USE = Set.of("taken");

    /**
     * Takes a {@link FrontendDemoEntry}, never raw input: the Receiver has turned the input into one. The Business
     * rule: a name already in use is refused.
     */
    public FrontendDemoOutcome submit(FrontendDemoEntry entry) {
        if (NAMES_IN_USE.contains(entry.name().strip().toLowerCase())) {
            LOG.infof("FRONTEND_DEMO_NAME_TAKEN name=%s", entry.name());
            return new FrontendDemoOutcome.NameTaken(entry.name());
        }
        LOG.infof("FRONTEND_DEMO_SUBMITTED name=%s quantity=%d from=%s to=%s",
            entry.name(), entry.quantity(), entry.from(), entry.to());
        return new FrontendDemoOutcome.Submitted(entry);
    }

    /** Fails on purpose, so the page can show what an unexpected server error looks like. */
    public void fail() {
        throw new IllegalStateException("The Frontend demo's Fail button: a server error on purpose");
    }
}
