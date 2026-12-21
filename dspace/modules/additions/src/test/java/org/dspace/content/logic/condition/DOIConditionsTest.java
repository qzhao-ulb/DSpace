/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.logic.condition;

import static org.dspace.identifier.doi.TestDOIs.doi;
import static org.dspace.identifier.doi.TestDOIs.item;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.dspace.content.Item;
import org.dspace.content.logic.LogicalStatementException;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;
import org.dspace.identifier.doi.DOIUnderEvaluation;
import org.dspace.identifier.service.DOIService;
import org.junit.After;
import org.junit.Test;

/**
 * Tests {@link DOIStatusCondition} and {@link DOIPrefixCondition}.
 */
public class DOIConditionsTest {

    private final Context context = mock(Context.class);

    @After
    public void clearDOIUnderEvaluation() {
        DOIUnderEvaluation.clear();
    }

    private static DOIStatusCondition statusCondition(Object statuses, DOIService doiService) {
        DOIStatusCondition condition = new DOIStatusCondition();
        condition.setParameters(Map.of(DOIStatusCondition.PARAM_STATUSES, statuses));
        condition.setDOIService(doiService);
        return condition;
    }

    private static DOIPrefixCondition prefixCondition(String prefix, DOIService doiService) {
        DOIPrefixCondition condition = new DOIPrefixCondition();
        condition.setParameters(Map.of(DOIPrefixCondition.PARAM_PREFIX, prefix));
        condition.setDOIService(doiService);
        return condition;
    }

    @Test
    public void statusesAcceptNamesCodesAndCommaSeparatedValues() {
        assertEquals(List.of(DOIIdentifierProvider.UPDATE_REGISTERED),
                     statusCondition(List.of("UPDATE_REGISTERED"), null).getStatuses());
        assertEquals(List.of(DOIIdentifierProvider.UPDATE_REGISTERED, DOIIdentifierProvider.IS_REGISTERED),
                     statusCondition("update_registered, 3", null).getStatuses());
    }

    @Test(expected = LogicalStatementException.class)
    public void unknownStatusIsAnError() {
        statusCondition(List.of("NO_SUCH_STATUS"), null).getStatuses();
    }

    @Test
    public void evaluatesTheDOIRowUnderEvaluation() throws Exception {
        Item item = item();
        DOIService doiService = mock(DOIService.class);
        // The item's other DOI row, which must not be looked at.
        DOI otherRow = doi("10.1111/old/1", DOIIdentifierProvider.UPDATE_REGISTERED, item);
        when(doiService.findDOIByDSpaceObject(any(), eq(item), anyList())).thenReturn(otherRow);

        DOIUnderEvaluation.set(doi("10.2222/new/1", DOIIdentifierProvider.IS_REGISTERED, item));

        assertFalse(statusCondition(List.of("UPDATE_REGISTERED"), doiService).getResult(context, item));
        assertTrue(statusCondition(List.of("IS_REGISTERED"), doiService).getResult(context, item));
        assertTrue(prefixCondition("10.2222", doiService).getResult(context, item));
        assertFalse(prefixCondition("10.1111", doiService).getResult(context, item));
    }

    @Test
    public void looksUpTheItemsDOIOutsideTheOrganiser() throws Exception {
        Item item = item();
        DOIService doiService = mock(DOIService.class);
        DOI row = doi("10.2222/new/1", DOIIdentifierProvider.UPDATE_REGISTERED, item);
        when(doiService.findDOIByDSpaceObject(any(), eq(item), anyList())).thenReturn(row);
        // A DOI under evaluation of another item must be ignored.
        Item otherItem = item();
        DOIUnderEvaluation.set(doi("10.1111/old/1", DOIIdentifierProvider.IS_REGISTERED, otherItem));

        assertTrue(statusCondition(List.of("UPDATE_REGISTERED"), doiService).getResult(context, item));
        assertTrue(prefixCondition("10.2222", doiService).getResult(context, item));
    }

    @Test
    public void itemWithoutDOIDoesNotMatch() {
        DOIService doiService = mock(DOIService.class);
        Item item = item();
        assertFalse(statusCondition(List.of("UPDATE_REGISTERED"), doiService).getResult(context, item));
        assertFalse(prefixCondition("10.2222", doiService).getResult(context, item));
    }

    @Test
    public void prefixIsMatchedCaseInsensitivelyAndAsAWholePrefix() {
        Item item = item();
        DOIService doiService = mock(DOIService.class);
        DOIPrefixCondition condition = prefixCondition("10.5555/", doiService);

        DOIUnderEvaluation.set(doi("10.5555/DSpace/1", DOIIdentifierProvider.UPDATE_REGISTERED, item));
        assertTrue(condition.getResult(context, item));

        DOI longerPrefix = doi("10.55551/dspace/1", DOIIdentifierProvider.UPDATE_REGISTERED, item);
        DOIUnderEvaluation.set(longerPrefix);
        assertFalse("10.5555 must not match 10.55551", condition.getResult(context, item));
    }
}
