/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import static org.dspace.identifier.doi.TestDOIs.doi;
import static org.dspace.identifier.doi.TestDOIs.item;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.logic.DefaultFilter;
import org.dspace.content.logic.LogicalStatement;
import org.dspace.content.logic.condition.DOIStatusCondition;
import org.dspace.content.logic.condition.MetadataValueMatchCondition;
import org.dspace.content.logic.operator.And;
import org.dspace.content.service.ItemService;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;
import org.dspace.identifier.service.DOIService;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests {@link FilteredDOIOrganiser} against an in-memory doi table, with the filter of
 * item-filters.xml: status UPDATE_REGISTERED and a DOI with the current prefix in dc.identifier.uri.
 */
public class FilteredDOIOrganiserTest {

    private static final String NEW_PREFIX = "10.2222";
    private static final String OLD_PREFIX = "10.1111";

    /** The in-memory doi table, ordered by id. */
    private final List<DOI> table = new ArrayList<>();
    private final List<String> updated = new ArrayList<>();
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    private Context context;
    private DOIService doiService;
    private DefaultFilter filter;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        context = mock(Context.class);
        when(context.reloadEntity(any())).thenAnswer(invocation -> invocation.getArgument(0));

        doiService = mock(DOIService.class);
        when(doiService.getDOIsByStatus(any(), anyList(), anyInt(), anyInt())).thenAnswer(invocation -> {
            List<Integer> statuses = invocation.getArgument(1);
            int limit = invocation.getArgument(2);
            int offset = invocation.getArgument(3);
            return table.stream().filter(doi -> statuses.contains(doi.getStatus()))
                        .skip(offset).limit(limit).collect(Collectors.toList());
        });

        DOIStatusCondition status = new DOIStatusCondition();
        status.setParameters(Map.of(DOIStatusCondition.PARAM_STATUSES, List.of("UPDATE_REGISTERED")));
        status.setDOIService(doiService);
        // dc.identifier.uri of each item: the DOI of its row, as DOIIdentifierProvider writes it.
        ItemService itemService = mock(ItemService.class);
        when(itemService.getMetadata(any(), eq("dc"), eq("identifier"), eq("uri"), eq(Item.ANY)))
            .thenAnswer(invocation -> {
                Item item = invocation.getArgument(0);
                List<MetadataValue> values = new ArrayList<>();
                for (DOI doi : table) {
                    if (doi.getDSpaceObject() == item) {
                        MetadataValue value = mock(MetadataValue.class);
                        when(value.getValue()).thenReturn("https://doi.org/" + doi.getDoi());
                        values.add(value);
                    }
                }
                return values;
            });
        // Same parameters as doi-uri-has-configured-prefix_condition in item-filters.xml.
        MetadataValueMatchCondition prefix = new MetadataValueMatchCondition();
        prefix.setParameters(Map.of("field", "dc.identifier.uri",
                                    "pattern", "^https?://(dx\\.)?doi\\.org/" + NEW_PREFIX + "/"));
        prefix.setItemService(itemService);
        And and = new And();
        and.setStatements(List.<LogicalStatement>of(status, prefix));
        filter = new DefaultFilter();
        filter.setStatement(and);
    }

    private DOI add(String prefix, int number, Integer status) {
        DOI doi = doi(prefix + "/dspace/" + number, status, item());
        table.add(doi);
        return doi;
    }

    private FilteredDOIOrganiser organiser() {
        return new FilteredDOIOrganiser(context, doiService, filter,
                                        new PrintStream(out, true, StandardCharsets.UTF_8),
                                        new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
    }

    /** Simulates DOIOrganiser#update: UPDATE_REGISTERED becomes IS_REGISTERED, unless listed as failing. */
    private FilteredDOIOrganiser.DOIUpdate simulatedUpdate(List<String> failing) {
        return doi -> {
            assertNull("The filter must see no DOI anymore during the update", DOIUnderEvaluation.get());
            updated.add(doi.getDoi());
            if (!failing.contains(doi.getDoi())) {
                doi.setStatus(DOIIdentifierProvider.IS_REGISTERED);
            }
        };
    }

    @Test
    public void updatesOnlyUpdateRegisteredDOIsWithTheNewPrefix() {
        DOI old = add(OLD_PREFIX, 1, DOIIdentifierProvider.UPDATE_REGISTERED);
        DOI newA = add(NEW_PREFIX, 2, DOIIdentifierProvider.UPDATE_REGISTERED);
        DOI beforeRegistration = add(NEW_PREFIX, 3, DOIIdentifierProvider.UPDATE_BEFORE_REGISTRATION);
        DOI oldBefore = add(OLD_PREFIX, 4, DOIIdentifierProvider.UPDATE_BEFORE_REGISTRATION);
        DOI newB = add(NEW_PREFIX, 5, DOIIdentifierProvider.UPDATE_REGISTERED);
        DOI registered = add(NEW_PREFIX, 6, DOIIdentifierProvider.IS_REGISTERED);

        FilteredDOIOrganiser.Result result = organiser().process(simulatedUpdate(List.of()), 2);

        assertEquals(List.of(newA.getDoi(), newB.getDoi()), updated);
        assertEquals(2, result.updated);
        assertEquals(0, result.failed);
        assertEquals(3, result.skipped);
        assertEquals(DOIIdentifierProvider.UPDATE_REGISTERED, old.getStatus());
        assertEquals(DOIIdentifierProvider.UPDATE_BEFORE_REGISTRATION, beforeRegistration.getStatus());
        assertEquals(DOIIdentifierProvider.UPDATE_BEFORE_REGISTRATION, oldBefore.getStatus());
        assertEquals(DOIIdentifierProvider.IS_REGISTERED, registered.getStatus());
        assertNull(DOIUnderEvaluation.get());
    }

    @Test
    public void everyMatchingDOIIsTriedOnceAcrossBatchesEvenIfSomeFail() {
        List<DOI> matching = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            add(OLD_PREFIX, 100 + i, DOIIdentifierProvider.UPDATE_REGISTERED);
            matching.add(add(NEW_PREFIX, i, DOIIdentifierProvider.UPDATE_REGISTERED));
        }
        List<String> failing = List.of(matching.get(1).getDoi(), matching.get(4).getDoi());

        FilteredDOIOrganiser.Result result = organiser().process(simulatedUpdate(failing), 3);

        assertEquals(matching.stream().map(DOI::getDoi).collect(Collectors.toList()), updated);
        assertEquals(5, result.updated);
        assertEquals(2, result.failed);
        assertEquals(7, result.skipped);
        for (DOI doi : matching) {
            assertEquals(failing.contains(doi.getDoi())
                             ? DOIIdentifierProvider.UPDATE_REGISTERED : DOIIdentifierProvider.IS_REGISTERED,
                         doi.getStatus());
        }
    }

    @Test
    public void anUpdateThatThrowsIsCountedAsFailedAndTheRunGoesOn() {
        DOI first = add(NEW_PREFIX, 1, DOIIdentifierProvider.UPDATE_REGISTERED);
        DOI second = add(NEW_PREFIX, 2, DOIIdentifierProvider.UPDATE_REGISTERED);

        FilteredDOIOrganiser.Result result = organiser().process(doi -> {
            updated.add(doi.getDoi());
            if (doi == first) {
                throw new IllegalStateException("registration agency down");
            }
            doi.setStatus(DOIIdentifierProvider.IS_REGISTERED);
        }, 1);

        assertEquals(List.of(first.getDoi(), second.getDoi()), updated);
        assertEquals(1, result.updated);
        assertEquals(1, result.failed);
    }

    /**
     * Known limitation of checking the prefix in the item's metadata: if an item has a DOI with the
     * old and one with the new prefix, both DOI rows pass the filter.
     */
    @Test
    public void oldDOIOfAnItemThatAlsoHasANewDOIPassesTheFilter() {
        DOI newDOI = add(NEW_PREFIX, 1, DOIIdentifierProvider.IS_REGISTERED);
        DOI oldDOI = doi(OLD_PREFIX + "/dspace/1", DOIIdentifierProvider.UPDATE_REGISTERED,
                         (Item) newDOI.getDSpaceObject());
        table.add(oldDOI);

        organiser().process(simulatedUpdate(List.of()), 10);

        assertEquals(List.of(oldDOI.getDoi()), updated);
    }

    @Test
    public void listModeChangesNothing() {
        add(OLD_PREFIX, 1, DOIIdentifierProvider.UPDATE_REGISTERED);
        DOI match = add(NEW_PREFIX, 2, DOIIdentifierProvider.UPDATE_REGISTERED);

        FilteredDOIOrganiser.Result result = organiser().process(null, 1);

        assertEquals(1, result.matched);
        assertEquals(1, result.skipped);
        assertEquals(0, result.updated);
        assertEquals(DOIIdentifierProvider.UPDATE_REGISTERED, match.getStatus());
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("doi:" + match.getDoi()));
    }

    @Test
    public void doiOfANonItemIsSkipped() {
        DOI doi = doi(NEW_PREFIX + "/dspace/1", DOIIdentifierProvider.UPDATE_REGISTERED, null);
        table.add(doi);
        FilteredDOIOrganiser.Result result = organiser().process(simulatedUpdate(List.of()), 10);

        assertEquals(1, result.skipped);
        assertEquals(List.of(), updated);
    }
}
