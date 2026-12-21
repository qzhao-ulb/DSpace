/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.dspace.content.Item;
import org.dspace.identifier.DOI;

/**
 * Creates DOI rows and items for tests that run without a database.
 */
public final class TestDOIs {

    private TestDOIs() { }

    private static class TestDOI extends DOI {
    }

    public static Item item() {
        Item item = mock(Item.class);
        when(item.getID()).thenReturn(UUID.randomUUID());
        return item;
    }

    public static DOI doi(String identifier, Integer status, Item item) {
        DOI doi = new TestDOI();
        doi.setDoi(identifier);
        doi.setStatus(status);
        doi.setDSpaceObject(item);
        return doi;
    }
}
