package nz.co.fernwork.crm.imports.importjob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.imports.importjob.CustomerCsvReader.CsvRow;
import nz.co.fernwork.crm.sales.spi.CustomerImportService.ImportedCustomer;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class CustomerCsvReaderTests {

    @Test
    void columnsAreMatchedIgnoringCaseSpacesAndDashesAndOtherColumnsAreIgnored() {
        List<CsvRow> rows = read("""
                Ignored, NAME ,Company Name,job-title,Phone,E-mail,Email,address_line1,Address Line2,Suburb,City,Postcode,Remark
                x,  Aroha Smith ,Smith Builders,Owner,021 555 1234,wrong,aroha@example.co.nz,1 Queen St,Flat 2,CBD,Auckland,1010,Likes decks
                """);

        assertThat(rows).hasSize(1);
        ImportedCustomer customer = rows.getFirst().customer();
        assertThat(customer.name()).isEqualTo("Aroha Smith");
        assertThat(customer.companyName()).contains("Smith Builders");
        assertThat(customer.jobTitle()).contains("Owner");
        assertThat(customer.phone()).contains("021 555 1234");
        assertThat(customer.email()).contains("aroha@example.co.nz");
        assertThat(customer.addressLine1()).contains("1 Queen St");
        assertThat(customer.addressLine2()).contains("Flat 2");
        assertThat(customer.suburb()).contains("CBD");
        assertThat(customer.city()).contains("Auckland");
        assertThat(customer.postcode()).contains("1010");
        assertThat(customer.remark()).contains("Likes decks");
    }

    @Test
    void rowsKeepTheirLineAndBlankValuesAndShortRowsAreEmpty() {
        List<CsvRow> rows = read("name,email,city\nAroha,a@example.co.nz,Auckland\n\nHemi,  ,\nKiri\n");

        assertThat(rows).extracting(CsvRow::line).containsExactly(2, 3, 4);
        assertThat(rows.get(1).customer().name()).isEqualTo("Hemi");
        assertThat(rows.get(1).customer().email()).isEmpty();
        assertThat(rows.get(1).customer().city()).isEmpty();
        // A row with fewer cells than the header
        assertThat(rows.get(2).customer().name()).isEqualTo("Kiri");
        assertThat(rows.get(2).customer().email()).isEqualTo(Optional.empty());
    }

    @Test
    void aMissingNameIsAnEmptyNameForTheRowToReport() {
        List<CsvRow> rows = read("name,email\n,a@example.co.nz\n");

        assertThat(rows.getFirst().customer().name()).isEmpty();
        assertThat(rows.getFirst().customer().email()).contains("a@example.co.nz");
    }

    @Test
    void aByteOrderMarkQuotedCommasQuotesAndNewlinesAreHandled() {
        byte[] body = "\uFEFFname,remark\n\"Ngata, Hemi\",\"He said \"\"hi\"\"\nand left\"\nT\u0101ne,\n"
                .getBytes(StandardCharsets.UTF_8);

        List<CsvRow> rows = CustomerCsvReader.read(body);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).customer().name()).isEqualTo("Ngata, Hemi");
        assertThat(rows.get(0).customer().remark()).contains("He said \"hi\"\nand left");
        assertThat(rows.get(1).customer().name()).isEqualTo("T\u0101ne");
    }

    @Test
    void aHeaderOnlyFileHasNoRows() {
        assertThat(read("name,email\n")).isEmpty();
    }

    @Test
    void twoThousandRowsAreAllowedAndOneMoreIsNot() {
        assertThat(read(rowsOf(CustomerCsvReader.MAX_ROWS))).hasSize(CustomerCsvReader.MAX_ROWS);

        assertThatThrownBy(() -> read(rowsOf(CustomerCsvReader.MAX_ROWS + 1)))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void aFileThatIsNotAValidCustomerCsvIsRefusedWithoutQuotingItsContent() {
        for (String bad : List.of(
                "",
                "email,city\na@example.co.nz,Auckland\n",
                "name,Name\nSecret Person,Secret Person\n",
                "name,remark\nSecret Person,\"never closed\n")) {
            assertThatThrownBy(() -> read(bad)).as("file: %s", bad).isInstanceOfSatisfying(CrmException.class, e -> {
                assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                assertThat(e.getMessage()).doesNotContain("Secret", "never closed");
            });
        }
    }

    private static List<CsvRow> read(String content) {
        return CustomerCsvReader.read(content.getBytes(StandardCharsets.UTF_8));
    }

    private static String rowsOf(int count) {
        StringBuilder csv = new StringBuilder("name\n");
        for (int i = 0; i < count; i++) {
            csv.append("Person ").append(i).append('\n');
        }
        return csv.toString();
    }
}
