package nz.co.fernwork.crm.invoicing.connection;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** Stores the hidden fields of the invoice form as names separated by commas. */
@Converter
class InvoiceFormFieldsConverter implements AttributeConverter<List<InvoiceFormField>, String> {

    @Override
    public String convertToDatabaseColumn(List<InvoiceFormField> fields) {
        return normalised(fields).stream().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public List<InvoiceFormField> convertToEntityAttribute(String names) {
        return names.isEmpty()
                ? List.of()
                : Arrays.stream(names.split(",")).map(InvoiceFormField::valueOf).toList();
    }

    /** Each field once, in the order of the form. */
    static List<InvoiceFormField> normalised(Collection<InvoiceFormField> fields) {
        return fields.stream().distinct().sorted().toList();
    }
}
