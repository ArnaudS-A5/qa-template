package com.example.qa.data;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests de câblage des gestionnaires de données.
 *
 */
class DataFileReaderHierarchyTest {

    @Test
    @DisplayName("CsvFileReaderWriter est un DataFileManager via AbstractDataFileManager")
    void csvFileReaderWriterRespecteLaHierarchie() {
        CsvFileReaderWriter readerWriter = new CsvFileReaderWriter(java.nio.file.Path.of("test.csv"));

        assertInstanceOf(AbstractDataFileManager.class, readerWriter);
        assertInstanceOf(DataFileManager.class, readerWriter);
    }

    @Test
    @DisplayName("ExcelFileReaderWriter est un DataFileManager via AbstractDataFileManager")
    void excelFileReaderWriterRespecteLaHierarchie() {
        ExcelFileReaderWriter readerWriter = new ExcelFileReaderWriter(java.nio.file.Path.of("test.xlsx"));

        assertInstanceOf(AbstractDataFileManager.class, readerWriter);
        assertInstanceOf(DataFileManager.class, readerWriter);
    }

    @Test
    @DisplayName("AbstractDataFileManager implémente bien l'interface DataFileManager")
    void abstractImplementeLInterface() {
        assertTrue(DataFileManager.class.isAssignableFrom(AbstractDataFileManager.class));
    }
}
