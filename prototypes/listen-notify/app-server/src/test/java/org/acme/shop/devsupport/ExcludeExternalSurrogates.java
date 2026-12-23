package org.acme.shop.devsupport;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;

/**
 * Leaves External surrogates out of an architecture test's class import. An External surrogate
 * ({@code org.acme.shop.external.<system>}, in an {@code external-<direction>-<technology>} module) stands in for
 * another system in dev and test; it is not part of this system, so no rule of the architecture tests applies to it.
 * Every test that imports the root package uses this option, so that a surrogate is skipped by its package, not
 * by luck of a module regex.
 */
public final class ExcludeExternalSurrogates implements ImportOption {
	private static final String EXTERNAL_PATH = "/org/acme/shop/external/";

	@Override
	public boolean includes(Location location) {
		return !location.contains(EXTERNAL_PATH);
	}
}
