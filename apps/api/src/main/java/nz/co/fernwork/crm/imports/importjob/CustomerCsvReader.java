package nz.co.fernwork.crm.imports.importjob;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import nz.co.fernwork.crm.sales.spi.CustomerImportService.ImportedCustomer;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.apache.commons.csv.CSVException;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;

/**
 * Reads the CSV file of a customer import (UTF-8, comma separated, the first line names the columns). Column
 * names are matched ignoring case, spaces and dashes: name, company_name, job_title, phone, email,
 * address_line1, address_line2, suburb, city, postcode, remark. Other columns are ignored.
 */
final class CustomerCsvReader {

    static final int MAX_ROWS = 2000;

    /** A row with the line of the file it came from (the header is line 1). */
    record CsvRow(int line, ImportedCustomer customer) {}

    private CustomerCsvReader() {}

    static List<CsvRow> read(byte[] content) {
        byte[] bytes = withoutByteOrderMark(content);
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
                .get();
        try (Reader reader = new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8);
                CSVParser parser = format.parse(reader)) {
            Map<String, String> columns = new HashMap<>();
            for (String header : parser.getHeaderMap().keySet()) {
                // "Name" and "name " are the same column once normalised: refuse instead of picking one
                if (columns.put(normalise(header), header) != null) {
                    throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file has a column twice");
                }
            }
            if (!columns.containsKey("name")) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file needs a column called name");
            }
            List<CsvRow> rows = new ArrayList<>();
            for (CSVRecord record : parser) {
                if (rows.size() == MAX_ROWS) {
                    throw new CrmException(
                            ErrorCode.VALIDATION_FAILED, "A file may have at most " + MAX_ROWS + " rows");
                }
                rows.add(new CsvRow(
                        (int) record.getRecordNumber() + 1,
                        new ImportedCustomer(
                                value(record, columns, "name").orElse(""),
                                value(record, columns, "company_name"),
                                value(record, columns, "job_title"),
                                value(record, columns, "phone"),
                                value(record, columns, "email"),
                                value(record, columns, "address_line1"),
                                value(record, columns, "address_line2"),
                                value(record, columns, "suburb"),
                                value(record, columns, "city"),
                                value(record, columns, "postcode"),
                                value(record, columns, "remark"))));
            }
            return rows;
        } catch (IllegalArgumentException | UncheckedIOException | CSVException e) {
            // A repeated column name, or a quote that is never closed. The message may hold file content
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file is not a valid CSV file");
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the file", e);
        }
    }

    private static Optional<String> value(CSVRecord record, Map<String, String> columns, String column) {
        String header = columns.get(column);
        if (header == null || !record.isSet(header)) {
            return Optional.empty();
        }
        return Optional.of(record.get(header).strip()).filter(text -> !text.isEmpty());
    }

    private static String normalise(String header) {
        return header.strip().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
    }

    private static byte[] withoutByteOrderMark(byte[] content) {
        boolean marked = content.length >= 3
                && (content[0] & 0xFF) == 0xEF
                && (content[1] & 0xFF) == 0xBB
                && (content[2] & 0xFF) == 0xBF;
        if (!marked) {
            return content;
        }
        byte[] rest = new byte[content.length - 3];
        System.arraycopy(content, 3, rest, 0, rest.length);
        return rest;
    }
}
