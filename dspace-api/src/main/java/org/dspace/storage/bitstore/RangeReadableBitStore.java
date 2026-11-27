/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import java.io.IOException;
import java.io.InputStream;

import org.dspace.content.Bitstream;

/**
 * @author Qin Zhao (ULB Darmstadt)
 * @date 27.11.2026
 */
public interface RangeReadableBitStore {
    InputStream getRange(Bitstream bitstream, long offset, long length) throws IOException;
}
