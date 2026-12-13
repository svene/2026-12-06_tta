package org.acme.shop.cross.htmlrender.infra;

import java.util.Collection;

/**
 * Every page of the Page table: one bean, provided by the app next to its {@code UiPage} enum, as
 * {@link UiRouteCatalog} is next to the route name enum. {@link PageTableCheck} checks it at boot.
 */
public interface UiPageCatalog {

    Collection<? extends UiPageDefinition> all();
}
