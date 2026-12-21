/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import org.dspace.identifier.DOI;

/**
 * Holds the row of the {@code doi} table that is being processed by the current thread.
 *
 * <p>Logical item filters only receive an {@link org.dspace.content.Item}. An item can have more
 * than one DOI row though, e.g. one with an old prefix and one with the current prefix. The
 * {@link FilteredDOIOrganiser} puts the row it is about to process here, so that DOI-related
 * conditions such as {@link org.dspace.content.logic.condition.DOIStatusCondition}
 * evaluate exactly that row and not another DOI of the same item.
 */
public final class DOIUnderEvaluation {

    private static final ThreadLocal<DOI> CURRENT = new ThreadLocal<>();

    private DOIUnderEvaluation() { }

    /**
     * @return the DOI row being processed by the current thread, or {@code null} if none.
     */
    public static DOI get() {
        return CURRENT.get();
    }

    /**
     * @param doi the DOI row the current thread is about to process.
     */
    public static void set(DOI doi) {
        CURRENT.set(doi);
    }

    /**
     * Forget the DOI row of the current thread.
     */
    public static void clear() {
        CURRENT.remove();
    }
}
