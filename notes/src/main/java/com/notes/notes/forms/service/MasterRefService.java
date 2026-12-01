package com.notes.notes.forms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.notes.notes.entity.authEntities.DataType;
import com.notes.notes.entity.moduleEntities.FieldData;
import com.notes.notes.entity.moduleEntities.Master;
import com.notes.notes.entity.moduleEntities.MasterField;
import com.notes.notes.forms.entity.FormField;
import com.notes.notes.repository.moduleRepo.MasterRepository;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything MASTER_REF fields need from the masters side: listing masters for the designer,
 * parsing an uploaded master WITHOUT saving it (it is only saved when the form is saved),
 * creating it then, and resolving a field's configured source to the list of values shown
 * in the entry dropdown.
 *
 * A field refers to a master by NAME and COLUMN NAME (not id), so deleting a master and
 * uploading a replacement with the same name makes the field work again.
 */
@Service
@RequiredArgsConstructor
public class MasterRefService {

    public static final int MAX_ROWS = 2000;
    public static final int MAX_COLUMNS = 20;
    private static final int MAX_CELL = 255;

    private final MasterRepository masterRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** An uploaded master held in memory (session) until the form is saved. */
    public record ParsedMaster(String name, List<String> columns, List<List<String>> rows) implements Serializable {
    }

    /** Dropdown contents for one field, or a message explaining why there are none. */
    @Getter
    public static class FieldOptions {
        private final List<String> options;
        private final String error;

        public FieldOptions(List<String> options, String error) {
            this.options = options;
            this.error = error;
        }
    }

    public record MasterInfo(String name, List<String> columns) {
    }

    /** Distinct non-blank values of every column of an uploaded master, for the designer preview. */
    public Map<String, List<String>> distinctValuesByColumn(ParsedMaster parsed) {
        Map<String, List<String>> out = new java.util.LinkedHashMap<>();
        for (int j = 0; j < parsed.columns().size(); j++) {
            Set<String> values = new LinkedHashSet<>();
            for (List<String> row : parsed.rows()) {
                String v = row.get(j);
                if (v != null && !v.isBlank()) {
                    values.add(v);
                }
            }
            out.put(parsed.columns().get(j), new ArrayList<>(values));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<MasterInfo> listMasters() {
        return masterRepository.findAll().stream()
                .sorted(Comparator.comparing(m -> m.getName() == null ? "" : m.getName().toLowerCase()))
                .map(m -> new MasterInfo(m.getName(), m.getFields().stream().map(MasterField::getFieldName).toList()))
                .toList();
    }

    public void requireNameFree(String name) {
        if (masterRepository.existsByName(name)) {
            throw new IllegalArgumentException("A master named \"" + name
                    + "\" already exists. Pick it from the existing masters instead of uploading it again.");
        }
    }

    // ---------------------------------------------------------------- parsing (no saving)

    public ParsedMaster parse(MultipartFile file) throws Exception {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        List<List<String>> lines = new ArrayList<>();
        if (filename.endsWith(".xlsx")) {
            try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
                Sheet sheet = workbook.getSheetAt(0);
                DataFormatter formatter = new DataFormatter();
                for (int i = 0; i <= sheet.getLastRowNum(); i++) {
                    Row row = sheet.getRow(i);
                    List<String> cells = new ArrayList<>();
                    if (row != null) {
                        int last = Math.max(row.getLastCellNum(), 0);
                        for (int j = 0; j < last; j++) {
                            Cell cell = row.getCell(j);
                            cells.add(cell == null ? "" : formatter.formatCellValue(cell).trim());
                        }
                    }
                    lines.add(cells);
                }
            }
        } else if (filename.endsWith(".csv")) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lines.add(splitCsv(line));
                }
            }
        } else {
            throw new IllegalArgumentException("Please upload an .xlsx or .csv file.");
        }
        return fromLines(lines);
    }

    private ParsedMaster fromLines(List<List<String>> lines) {
        if (lines.size() < 2) {
            throw new IllegalArgumentException(
                    "The file needs the master name in row 1, the column names in row 2, then the data rows.");
        }
        String name = lines.get(0).isEmpty() ? "" : lines.get(0).get(0).trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Row 1 must contain the master name.");
        }
        name = name.substring(0, Math.min(name.length(), 100));

        List<String> columns = new ArrayList<>();
        for (String header : lines.get(1)) {
            String h = header.trim();
            if (!h.isEmpty()) {
                columns.add(h.substring(0, Math.min(h.length(), MAX_CELL)));
            }
        }
        if (columns.isEmpty()) {
            throw new IllegalArgumentException("Row 2 must contain the column names.");
        }
        if (columns.size() > MAX_COLUMNS) {
            throw new IllegalArgumentException("A master can have at most " + MAX_COLUMNS + " columns.");
        }
        if (new HashSet<>(columns).size() != columns.size()) {
            throw new IllegalArgumentException("Column names must be different from each other.");
        }

        List<List<String>> rows = new ArrayList<>();
        for (int i = 2; i < lines.size(); i++) {
            List<String> source = lines.get(i);
            List<String> row = new ArrayList<>();
            boolean any = false;
            for (int j = 0; j < columns.size(); j++) {
                String v = j < source.size() ? source.get(j).trim() : "";
                if (v.length() > MAX_CELL) {
                    v = v.substring(0, MAX_CELL);
                }
                if (!v.isEmpty()) {
                    any = true;
                }
                row.add(v);
            }
            if (any) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file has no data rows.");
        }
        if (rows.size() > MAX_ROWS) {
            throw new IllegalArgumentException("A master uploaded from a form can have at most " + MAX_ROWS + " rows.");
        }
        return new ParsedMaster(name, columns, rows);
    }

    /** Minimal CSV line split that understands "quoted, values". */
    private List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    // ---------------------------------------------------------------- saving (when the form is saved)

    /**
     * Creates a real master from a staged upload. Blank cells are stored as empty strings so
     * every column keeps the same number of values and rows stay aligned.
     */
    @Transactional
    public Master createMaster(ParsedMaster parsed) {
        requireNameFree(parsed.name());
        Master master = new Master();
        master.setName(parsed.name());
        List<MasterField> fields = new ArrayList<>();
        for (String column : parsed.columns()) {
            MasterField mf = new MasterField();
            mf.setFieldName(column);
            mf.setDataType(DataType.STRING);
            mf.setMaster(master);
            fields.add(mf);
        }
        master.setFields(fields);
        for (List<String> row : parsed.rows()) {
            for (int j = 0; j < fields.size(); j++) {
                FieldData data = new FieldData();
                data.setValue(row.get(j));
                data.setField(fields.get(j));
                fields.get(j).getFieldData().add(data);
            }
        }
        return masterRepository.save(master);
    }

    // ---------------------------------------------------------------- config

    /**
     * Checks a MASTER_REF field's config JSON and returns it in normalised form. {@code stagedMaster}
     * is the master that will be created from an upload for this field, if any.
     */
    @Transactional(readOnly = true)
    public String validateConfig(FormField field, ParsedMaster stagedMaster) {
        String raw = field.getConfig();
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Choose where the list for \"" + field.getLabel() + "\" comes from.");
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("The list setup for \"" + field.getLabel() + "\" is not valid.");
        }
        String source = node.path("source").asText("");
        if ("OPTIONS".equals(source)) {
            List<String> options = new ArrayList<>();
            for (JsonNode o : node.path("options")) {
                String v = o.asText("").trim();
                if (!v.isEmpty()) {
                    v = v.substring(0, Math.min(v.length(), MAX_CELL));
                    if (!options.contains(v)) {
                        options.add(v);
                    }
                }
            }
            if (options.isEmpty()) {
                throw new IllegalArgumentException("Add at least one option for \"" + field.getLabel() + "\".");
            }
            return toJson(Map.of("source", "OPTIONS", "options", options));
        }
        if ("MASTER".equals(source)) {
            String masterName = node.path("masterName").asText("").trim();
            String columnName = node.path("columnName").asText("").trim();
            if (masterName.isEmpty() || columnName.isEmpty()) {
                throw new IllegalArgumentException("Pick a master and a column for \"" + field.getLabel() + "\".");
            }
            List<String> columns;
            if (stagedMaster != null) {
                if (!stagedMaster.name().equals(masterName)) {
                    throw new IllegalArgumentException("The uploaded file for \"" + field.getLabel()
                            + "\" does not match the chosen master. Upload it again.");
                }
                columns = stagedMaster.columns();
            } else {
                Master master = masterRepository.findAllByName(masterName).stream().findFirst().orElse(null);
                if (master == null) {
                    throw new IllegalArgumentException("Master \"" + masterName + "\" does not exist.");
                }
                columns = master.getFields().stream().map(MasterField::getFieldName).toList();
            }
            if (!columns.contains(columnName)) {
                throw new IllegalArgumentException(
                        "Column \"" + columnName + "\" is not in master \"" + masterName + "\".");
            }
            return toJson(Map.of("source", "MASTER", "masterName", masterName, "columnName", columnName));
        }
        throw new IllegalArgumentException("Choose where the list for \"" + field.getLabel() + "\" comes from.");
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** True if this field's list is made of typed-in options (as opposed to a master). */
    public boolean isOptionsSource(FormField field) {
        return field.getConfig() != null && isOptionsConfig(field.getConfig());
    }

    public boolean isOptionsConfig(String config) {
        try {
            return "OPTIONS".equals(objectMapper.readTree(config).path("source").asText());
        } catch (Exception e) {
            return false;
        }
    }

    /** The typed-in options of an OPTIONS field as a JSON array of strings, for the Edit Form screen. */
    public String optionsAsJson(FormField field) {
        try {
            return objectMapper.readTree(field.getConfig()).path("options").toString();
        } catch (Exception e) {
            return "[]";
        }
    }

    /** One-line description of a field's source, for the Edit Form screen. */
    public String describe(FormField field) {
        try {
            JsonNode node = objectMapper.readTree(field.getConfig());
            if ("OPTIONS".equals(node.path("source").asText())) {
                List<String> options = new ArrayList<>();
                node.path("options").forEach(o -> options.add(o.asText()));
                return "Options: " + String.join(", ", options);
            }
            return "Master: " + node.path("masterName").asText() + " → column " + node.path("columnName").asText();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- resolving (entry page)

    /** The values for a MASTER_REF field, read fresh from the master each time the page opens. */
    @Transactional(readOnly = true)
    public FieldOptions optionsFor(FormField field) {
        String raw = field.getConfig();
        if (raw == null || raw.isBlank()) {
            return new FieldOptions(List.of(), null);   // legacy field with no source: behaves as before
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(raw);
        } catch (Exception e) {
            return new FieldOptions(List.of(), "The list for this field is not set up correctly.");
        }
        if ("OPTIONS".equals(node.path("source").asText())) {
            List<String> options = new ArrayList<>();
            node.path("options").forEach(o -> options.add(o.asText()));
            return new FieldOptions(options, null);
        }
        return masterValues(node.path("masterName").asText(""), node.path("columnName").asText(""));
    }

    /** The distinct, non-blank values of one column of a master, or a message if it is missing. */
    @Transactional(readOnly = true)
    public FieldOptions masterValues(String masterName, String columnName) {
        Master master = masterRepository.findAllByName(masterName).stream().findFirst().orElse(null);
        if (master == null) {
            return new FieldOptions(List.of(), "Master \"" + masterName
                    + "\" is missing. Upload the master named \"" + masterName + "\" (column \"" + columnName + "\").");
        }
        MasterField column = master.getFields().stream()
                .filter(f -> columnName.equals(f.getFieldName())).findFirst().orElse(null);
        if (column == null) {
            return new FieldOptions(List.of(), "Column \"" + columnName + "\" is missing from master \""
                    + masterName + "\". Upload the needed master.");
        }
        Set<String> values = new LinkedHashSet<>();
        for (FieldData data : column.getFieldData()) {
            String v = data.getValue() == null ? "" : data.getValue().trim();
            if (!v.isEmpty()) {
                values.add(v);
            }
        }
        return new FieldOptions(new ArrayList<>(values), null);
    }
}
