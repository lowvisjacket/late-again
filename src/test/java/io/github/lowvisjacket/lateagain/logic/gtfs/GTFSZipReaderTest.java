package io.github.lowvisjacket.lateagain.logic.gtfs;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class GTFSZipReaderTest {

    @Test
    void parseLineHandlesQuotesAndEscapes() throws Exception {
        assertThat(GTFSZipReader.CsvParser.parseLine("a,\"b,c\",\"say \"\"hi\"\"\",,e"))
                .containsExactly("a", "b,c", "say \"hi\"", "", "e");
    }

    @Test
    void parseSkipsBomAndBlankLinesAndHandlesCrlf() throws Exception {
        String csv = "﻿stop_id,stop_name\r\n1,\"Mall, East\"\r\n\r\n2,Uptown\r\n";
        List<Map<String, String>> rows = new ArrayList<>();
        GTFSZipReader.CsvParser.parse(new StringReader(csv), rows::add);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("stop_id", "1").containsEntry("stop_name", "Mall, East");
        assertThat(rows.get(1)).containsEntry("stop_name", "Uptown");
    }

    @Test
    void parseKeepsNewlineInsideQuotesAndFillsMissingValues() throws Exception {
        List<Map<String, String>> rows = new ArrayList<>();
        GTFSZipReader.CsvParser.parse(new StringReader("a,b,c\n\"line1\nline2\",x\n"), rows::add);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("a", "line1\nline2").containsEntry("b", "x").containsEntry("c", "");
    }

    @Test
    void readsOnlyRequestedFilesAndKeepsZipOpenBetweenEntries() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            add(zip, "feed/stops.txt", "stop_id,stop_lat,stop_lon\n1,44.9,-93.2\n");
            add(zip, "feed/agency.txt", "agency_id\n0\n");
            add(zip, "shapes.txt", "shape_id,shape_pt_sequence\ns1,1\ns1,2\n");
        }

        List<Map<String, String>> stops = new ArrayList<>();
        List<Map<String, String>> shapes = new ArrayList<>();
        GTFSZipReader.read(new ByteArrayInputStream(bytes.toByteArray()),
                Map.of("stops.txt", stops::add, "shapes.txt", shapes::add));

        assertThat(stops).hasSize(1);
        assertThat(stops.get(0)).containsEntry("stop_lat", "44.9");
        assertThat(shapes).hasSize(2);
    }

    private static void add(ZipOutputStream zip, String name, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
