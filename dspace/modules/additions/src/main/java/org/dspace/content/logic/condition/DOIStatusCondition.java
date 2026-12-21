/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.logic.condition;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.dspace.content.Item;
import org.dspace.content.logic.LogicalStatementException;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;

/**
 * True if the item's DOI row (see {@link AbstractDOICondition}) has one of the configured statuses.
 *
 * <p>Parameter {@code statuses}: a list of status names as defined in {@link DOIIdentifierProvider}
 * (e.g. {@code UPDATE_REGISTERED}, {@code IS_REGISTERED}) or their numeric codes. A single string
 * may hold several values separated by commas.
 *
 * <pre>
 * &lt;bean id="doi-status-update-registered_condition"
 *       class="org.dspace.content.logic.condition.DOIStatusCondition"&gt;
 *     &lt;property name="parameters"&gt;
 *         &lt;map&gt;
 *             &lt;entry key="statuses"&gt;
 *                 &lt;list&gt;&lt;value&gt;UPDATE_REGISTERED&lt;/value&gt;&lt;/list&gt;
 *             &lt;/entry&gt;
 *         &lt;/map&gt;
 *     &lt;/property&gt;
 * &lt;/bean&gt;
 * </pre>
 */
public class DOIStatusCondition extends AbstractDOICondition {

    public static final String PARAM_STATUSES = "statuses";

    private static final Map<String, Integer> STATUS_CODES = readStatusCodes();

    @Override
    protected boolean getResult(Context context, Item item, DOI doi) throws LogicalStatementException {
        List<Integer> statuses = getStatuses();
        boolean result = statuses.contains(doi.getStatus());
        log.debug("DOI {} has status {}, configured statuses {}: {}", doi.getDoi(), doi.getStatus(),
                  statuses, result);
        return result;
    }

    /**
     * @return the configured statuses as numeric codes
     * @throws LogicalStatementException if no status or an unknown status is configured
     */
    public List<Integer> getStatuses() throws LogicalStatementException {
        Object value = getParameter(PARAM_STATUSES);
        List<String> names = new ArrayList<>();
        if (value instanceof Collection) {
            for (Object entry : (Collection<?>) value) {
                names.addAll(split(String.valueOf(entry)));
            }
        } else if (value != null) {
            names.addAll(split(String.valueOf(value)));
        }
        if (names.isEmpty()) {
            throw new LogicalStatementException(getClass().getSimpleName()
                + " needs the parameter '" + PARAM_STATUSES + "'.");
        }
        List<Integer> codes = new ArrayList<>(names.size());
        for (String name : names) {
            codes.add(toCode(name));
        }
        return codes;
    }

    private static List<String> split(String value) {
        List<String> result = new ArrayList<>();
        for (String part : StringUtils.split(value, ',')) {
            if (StringUtils.isNotBlank(part)) {
                result.add(part.trim());
            }
        }
        return result;
    }

    private static Integer toCode(String name) throws LogicalStatementException {
        if (StringUtils.isNumeric(name)) {
            return Integer.valueOf(name);
        }
        Integer code = STATUS_CODES.get(name.toUpperCase(Locale.ROOT));
        if (code == null) {
            throw new LogicalStatementException("Unknown DOI status '" + name + "'. Known statuses: "
                + STATUS_CODES.keySet());
        }
        return code;
    }

    /**
     * Collect the status constants (public static final Integer fields) of DOIIdentifierProvider,
     * so that new statuses of a future DSpace version are known without changing this class.
     */
    private static Map<String, Integer> readStatusCodes() {
        Map<String, Integer> codes = new HashMap<>();
        for (Field field : DOIIdentifierProvider.class.getFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers)
                && Integer.class.equals(field.getType())) {
                try {
                    codes.put(field.getName(), (Integer) field.get(null));
                } catch (IllegalAccessException e) {
                    // public field, cannot happen
                }
            }
        }
        return codes;
    }
}
