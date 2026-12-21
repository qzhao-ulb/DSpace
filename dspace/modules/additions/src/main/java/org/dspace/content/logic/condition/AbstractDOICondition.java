/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.logic.condition;

import java.sql.SQLException;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.logic.LogicalStatementException;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;
import org.dspace.identifier.doi.DOIUnderEvaluation;
import org.dspace.identifier.factory.IdentifierServiceFactory;
import org.dspace.identifier.service.DOIService;

/**
 * Base class for conditions that look at the row of the {@code doi} table of an item.
 *
 * <p>If a {@link org.dspace.identifier.doi.FilteredDOIOrganiser} is processing a DOI
 * row of the evaluated item ({@link DOIUnderEvaluation}), exactly that row is evaluated.
 * Otherwise the item's DOI row that is not {@code DELETED} is looked up in the database.
 */
public abstract class AbstractDOICondition extends AbstractCondition {

    protected final Logger log = LogManager.getLogger(getClass());

    private DOIService doiService;

    @Override
    public boolean getResult(Context context, Item item) throws LogicalStatementException {
        if (!super.getResult(context, item)) {
            return false;
        }
        DOI doi = getDOI(context, item);
        return doi != null && getResult(context, item, doi);
    }

    /**
     * Evaluate the condition for one DOI row of the item.
     *
     * @param context DSpace context
     * @param item    the evaluated item
     * @param doi     the DOI row of the item, never {@code null}
     * @return the result of the condition
     * @throws LogicalStatementException if the condition is misconfigured
     */
    protected abstract boolean getResult(Context context, Item item, DOI doi) throws LogicalStatementException;

    /**
     * @param context DSpace context
     * @param item    the evaluated item
     * @return the DOI row to evaluate, or {@code null} if the item has none.
     */
    protected DOI getDOI(Context context, Item item) {
        DOI current = DOIUnderEvaluation.get();
        if (current != null) {
            DSpaceObject dso = current.getDSpaceObject();
            if (dso != null && item.getID().equals(dso.getID())) {
                return current;
            }
        }
        try {
            return getDOIService().findDOIByDSpaceObject(context, item, List.of(DOIIdentifierProvider.DELETED));
        } catch (SQLException e) {
            throw new LogicalStatementException("Cannot look up the DOI of item " + item.getID(), e);
        }
    }

    /**
     * @param doiService the DOI service to use (for tests); defaults to the configured service.
     */
    public void setDOIService(DOIService doiService) {
        this.doiService = doiService;
    }

    protected DOIService getDOIService() {
        if (doiService == null) {
            doiService = IdentifierServiceFactory.getInstance().getDOIService();
        }
        return doiService;
    }

    /**
     * @param name the name of a parameter
     * @return the parameter's value, or {@code null} if not set
     */
    protected Object getParameter(String name) {
        return getParameters() == null ? null : getParameters().get(name);
    }
}
