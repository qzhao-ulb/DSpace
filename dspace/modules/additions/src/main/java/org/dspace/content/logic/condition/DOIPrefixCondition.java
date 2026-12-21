/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.logic.condition;

import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.dspace.content.Item;
import org.dspace.content.logic.LogicalStatementException;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.services.factory.DSpaceServicesFactory;

/**
 * True if the item's DOI row (see {@link AbstractDOICondition}) belongs to the configured prefix.
 *
 * <p>Parameter {@code prefix}: the DOI prefix, e.g. {@code 10.12345}. Use
 * {@code ${identifier.doi.prefix}} to follow the prefix configured in local.cfg. If the parameter
 * is missing, the property {@code identifier.doi.prefix} is used. DOIs are compared
 * case-insensitively, as DOIs are case-insensitive.
 */
public class DOIPrefixCondition extends AbstractDOICondition {

    public static final String PARAM_PREFIX = "prefix";
    public static final String CFG_PREFIX = "identifier.doi.prefix";

    @Override
    protected boolean getResult(Context context, Item item, DOI doi) throws LogicalStatementException {
        String prefix = getPrefix();
        String identifier = doi.getDoi();
        boolean result = identifier != null
            && identifier.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT) + "/");
        log.debug("DOI {} has prefix {}: {}", identifier, prefix, result);
        return result;
    }

    /**
     * @return the configured prefix, without a trailing slash
     * @throws LogicalStatementException if no prefix is configured
     */
    public String getPrefix() throws LogicalStatementException {
        Object value = getParameter(PARAM_PREFIX);
        String prefix = value == null ? null : String.valueOf(value);
        if (StringUtils.isBlank(prefix)) {
            prefix = DSpaceServicesFactory.getInstance().getConfigurationService().getProperty(CFG_PREFIX);
        }
        if (StringUtils.isBlank(prefix)) {
            throw new LogicalStatementException(getClass().getSimpleName() + " needs the parameter '"
                + PARAM_PREFIX + "' or the property '" + CFG_PREFIX + "'.");
        }
        return StringUtils.removeEnd(prefix.trim(), "/");
    }
}
