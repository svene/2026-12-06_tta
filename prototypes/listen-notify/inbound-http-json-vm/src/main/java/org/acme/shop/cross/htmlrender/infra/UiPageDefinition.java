package org.acme.shop.cross.htmlrender.infra;

import java.util.List;

/**
 * A page of the Page table, as infra sees it: implemented by the app's {@code UiPage} enum, so infra never names it.
 * {@link PageReceiver} answers a {@code GET} of {@link #path()} with the shell, whatever the page; the table says which
 * routes make up the page. The first page of the table is the default page: {@code /} answers a redirect to it.
 */
public interface UiPageDefinition {

    /** The constant's name: the key of the generated TypeScript table and a member of the {@code UiPage} union. */
    String name();

    /** The Page URL: a plain path, starting with {@code /}, never one of Quarkus's own ({@link PageTableCheck}). */
    String path();

    /**
     * The page's title, a Message code of {@code en.json} without parameters, {@code "reservation.tables.title"}: the
     * browser translates it into the Menu entry and the document title.
     */
    String title();

    /** The component routes whose envelopes make up the page, in order. */
    List<PageRoute> routes();
}
