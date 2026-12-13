package org.acme.shop.cross.htmlrender.infra;

import java.util.List;

/**
 * A page of the Page table, as infra sees it: implemented by the app's {@code UiPage} enum, so infra never names it.
 * The Front server answers a {@code GET} of {@link #path()} with the page's routes, rendered in order. The first page of
 * the table is the default page: the Front server answers {@code /} with a redirect to it.
 */
public interface UiPageDefinition {

    /** The constant's name: the key of the generated TypeScript table and a member of the {@code UiPage} union. */
    String name();

    /** The Page URL: a plain path, starting with {@code /}, never under {@code /uiroute/} or {@code /assets/}. */
    String path();

    /** The page's title: the shell's {@code <title>} and the text of its menu entry. */
    String title();

    /** The component routes whose envelopes make up the page, in order. */
    List<PageRoute> routes();
}
