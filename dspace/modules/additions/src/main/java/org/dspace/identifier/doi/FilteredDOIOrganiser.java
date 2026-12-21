/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import java.io.PrintStream;
import java.sql.SQLException;
import java.util.List;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.HelpFormatter;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.logic.Filter;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;
import org.dspace.identifier.factory.IdentifierServiceFactory;
import org.dspace.identifier.service.DOIService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.dspace.utils.DSpace;

/**
 * Sends updated metadata to the DOI registration agency, like {@code doi-organiser -u}, but only
 * for the DOIs whose item passes a logical item filter defined in {@code item-filters.xml}.
 *
 * <p>All DOI rows queued for an update ({@code UPDATE_BEFORE_REGISTRATION}, {@code UPDATE_RESERVED},
 * {@code UPDATE_REGISTERED}) are candidates. Which of them are really updated is decided by the
 * filter only, e.g. by combining
 * {@link org.dspace.content.logic.condition.DOIStatusCondition} with a
 * {@link org.dspace.content.logic.condition.MetadataValueMatchCondition} on the DOI prefix and any
 * other item condition. While the filter runs, the processed DOI row is available through
 * {@link DOIUnderEvaluation}, so that DOI conditions evaluate that row even if the item has several.
 *
 * <p>The update itself is done by {@link DOIOrganiser#update(DOI)} of DSpace, so status changes,
 * error handling and alert mails are the same as with {@code doi-organiser -u}. DOIs rejected by
 * the filter are left untouched and stay queued.
 *
 * <p>The filter is the Spring bean named by the option {@code --filter} or by the property
 * {@value #CFG_FILTER} (default {@value #DEFAULT_FILTER}). Without a filter nothing is updated.
 */
public class FilteredDOIOrganiser {

    private static final Logger LOG = LogManager.getLogger(FilteredDOIOrganiser.class);

    public static final String CFG_FILTER = "doi-organiser.filtered.update.filter";
    public static final String DEFAULT_FILTER = "doi-update_filter";

    /** The DOI rows that are queued for an update of their metadata. */
    public static final List<Integer> CANDIDATE_STATUSES = List.of(
        DOIIdentifierProvider.UPDATE_BEFORE_REGISTRATION,
        DOIIdentifierProvider.UPDATE_RESERVED,
        DOIIdentifierProvider.UPDATE_REGISTERED);

    static final int BATCH_SIZE = 100;

    /**
     * The update of one DOI row, {@link DOIOrganiser#update(DOI)} in production.
     */
    @FunctionalInterface
    public interface DOIUpdate {
        void update(DOI doi) throws Exception;
    }

    /**
     * Counts of one run.
     */
    public static class Result {
        /** Candidates that passed the filter (in list mode: that would be updated). */
        public int matched;
        /** Candidates that passed the filter and left the update queue. */
        public int updated;
        /** Candidates that passed the filter but are still queued after the update. */
        public int failed;
        /** Candidates rejected by the filter, or not belonging to an item. */
        public int skipped;
    }

    private final Context context;
    private final DOIService doiService;
    private final Filter filter;
    private final PrintStream out;
    private final PrintStream err;

    public FilteredDOIOrganiser(Context context, DOIService doiService, Filter filter,
                                PrintStream out, PrintStream err) {
        this.context = context;
        this.doiService = doiService;
        this.filter = filter;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        Context context = new Context();
        context.turnOffAuthorisationSystem();
        int status = runCLI(context, args, System.out, System.err);
        try {
            context.complete();
        } catch (SQLException e) {
            System.err.println("Cannot save changes to database: " + e.getMessage());
            status = 1;
        }
        System.exit(status);
    }

    /**
     * Parse the command line and run.
     *
     * @return exit status, 0 on success
     */
    static int runCLI(Context context, String[] args, PrintStream out, PrintStream err) {
        Options options = new Options();
        options.addOption("h", "help", false, "Show this help.");
        options.addOption("l", "list", false,
            "List the DOIs that pass the filter and would be updated. Changes nothing.");
        options.addOption("u", "update", false,
            "Send updated metadata for the DOIs that pass the filter.");
        options.addOption(Option.builder("f").longOpt("filter").hasArg().argName("bean")
            .desc("Name of the filter bean in item-filters.xml. Default: the property " + CFG_FILTER
                + ", or " + DEFAULT_FILTER + " if that is not set.").get());

        CommandLine line;
        try {
            line = new DefaultParser().parse(options, args);
        } catch (ParseException e) {
            err.println(e.getMessage());
            return 1;
        }
        if (line.hasOption('h') || !(line.hasOption('l') || line.hasOption('u'))) {
            new HelpFormatter().printHelp("dspace doi-organiser-filtered", options, true);
            return line.hasOption('h') ? 0 : 1;
        }

        String filterName = line.getOptionValue('f', DSpaceServicesFactory.getInstance()
            .getConfigurationService().getProperty(CFG_FILTER, DEFAULT_FILTER));
        Filter filter = StringUtils.isBlank(filterName) ? null : DSpaceServicesFactory.getInstance()
            .getServiceManager().getServiceByName(filterName.trim(), Filter.class);
        if (filter == null) {
            err.println("There is no filter bean '" + filterName + "' in item-filters.xml. Nothing done.");
            return 1;
        }
        out.println("Using filter '" + filterName.trim() + "'.");

        FilteredDOIOrganiser organiser = new FilteredDOIOrganiser(context,
            IdentifierServiceFactory.getInstance().getDOIService(), filter, out, err);

        if (line.hasOption('l')) {
            Result result = organiser.process(null, BATCH_SIZE);
            out.format("%d DOI(s) would be updated, %d skipped by the filter.%n",
                       result.matched, result.skipped);
        }
        if (line.hasOption('u')) {
            DOIOrganiser doiOrganiser = new DOIOrganiser(context,
                new DSpace().getSingletonService(DOIIdentifierProvider.class));
            Result result = organiser.process(doiOrganiser::update, BATCH_SIZE);
            out.format("%d DOI(s) updated, %d failed, %d skipped by the filter.%n",
                       result.updated, result.failed, result.skipped);
            if (result.failed > 0) {
                return 1;
            }
        }
        return 0;
    }

    /**
     * Go through all DOI rows queued for an update, in batches, and update those passing the
     * filter.
     *
     * <p>Rows that pass the filter and are updated successfully leave the queue, so the paging
     * offset only moves past rows that are still queued afterwards: the ones skipped by the
     * filter, the ones whose update failed, and all of them in list mode. Every row is therefore
     * looked at exactly once per run and the loop terminates.
     *
     * @param update    the update to run, or {@code null} to only list the matching rows
     * @param batchSize number of rows to read per query
     * @return the counts of this run
     */
    public Result process(DOIUpdate update, int batchSize) {
        Result result = new Result();
        int offset = 0;
        try {
            List<DOI> batch;
            do {
                batch = doiService.getDOIsByStatus(context, CANDIDATE_STATUSES, batchSize, offset);
                for (DOI doi : batch) {
                    doi = context.reloadEntity(doi);
                    if (!passesFilter(doi)) {
                        result.skipped++;
                        offset++;
                        continue;
                    }
                    result.matched++;
                    if (update == null) {
                        out.println(DOI.SCHEME + doi.getDoi() + " (item "
                                        + doi.getDSpaceObject().getID() + ")");
                        offset++;
                        continue;
                    }
                    String identifier = doi.getDoi();
                    try {
                        update.update(doi);
                        context.commit();
                    } catch (Exception e) {
                        err.format("Update of DOI %s failed: %s%n", identifier, e.getMessage());
                        LOG.error("Update of DOI {} failed", identifier, e);
                        context.rollback();
                    }
                    DOI processed = context.reloadEntity(doi);
                    if (processed != null && CANDIDATE_STATUSES.contains(processed.getStatus())) {
                        // DOIOrganiser#update reports most errors by log and mail only.
                        result.failed++;
                        offset++;
                    } else {
                        result.updated++;
                    }
                }
            } while (!batch.isEmpty());
        } catch (SQLException e) {
            err.println("Error in database connection: " + e.getMessage());
            LOG.error("Error in database connection", e);
            result.failed++;
        }
        return result;
    }

    private boolean passesFilter(DOI doi) {
        DSpaceObject dso = doi.getDSpaceObject();
        if (!(dso instanceof Item)) {
            LOG.debug("DOI {} does not belong to an item, skipped.", doi.getDoi());
            return false;
        }
        DOIUnderEvaluation.set(doi);
        try {
            boolean result = filter.getResult(context, (Item) dso);
            LOG.debug("Filter result for DOI {}: {}", doi.getDoi(), result);
            return result;
        } catch (RuntimeException e) {
            err.format("Filter failed for DOI %s, skipped: %s%n", doi.getDoi(), e.getMessage());
            LOG.error("Filter failed for DOI {}", doi.getDoi(), e);
            return false;
        } finally {
            DOIUnderEvaluation.clear();
        }
    }
}
