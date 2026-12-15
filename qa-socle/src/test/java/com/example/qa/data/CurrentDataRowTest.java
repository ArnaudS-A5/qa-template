package com.example.qa.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CurrentDataRowTest {
	@TempDir Path directory;

	@Test
	void scenarioUsesOnlyHeadersAndKeepsTheSameRow() throws IOException {
		Path file = directory.resolve("ContratTest.csv");
		Files.writeString(file, "ID;reference;nom\n1;;Martin\n");
		DataRow jdd = DataFiles.csv(file, ';').currentRow();
		assertEquals("Martin", jdd.getValue("nom"));
		assertEquals("", jdd.getValue("reference"));
		jdd.setValue("reference", "000042");
		assertEquals("000042", jdd.getValue("reference"));
		assertEquals("000042", DataFiles.csv(file, ';').getValue("reference"));
		Files.delete(file);
		assertEquals("Martin", jdd.getValue("nom"));
	}

	@Test
	void viewRechecksTheCurrentRowAfterTableReplacement() throws IOException {
		Path file = directory.resolve("ContratTest.csv");
		Files.writeString(file, "ID;nom\n1;Martin\n");
		DataFileManager data = DataFiles.csv(file, ';');
		DataRow jdd = data.currentRow();
		assertEquals("Martin", data.getValue("nom"));
		data.setValue("nom", "Dupont");
		assertEquals("Dupont", jdd.getValue("nom"));
		data.writeRows(List.of(Map.of("nom", "Anne"), Map.of("nom", "Zoé")));
		String before = Files.readString(file);
		checkError(file, () -> jdd.setValue("nom", "X"));
		checkError(file, () -> data.getValue("nom"));
		assertEquals(before, Files.readString(file));
	}

	@Test
	void twoBoundRowsShareTheFileButNeverChangeEachOthersTarget() throws IOException {
		Path file = directory.resolve("ContratTest.csv");
		Files.writeString(file, "ID;nom;reference\n1;Martin;0001\n2;Dupont;\n");
		var data = DataFiles.csv(file, ';');
		DataRow first = new DataRow(data, () -> 0);
		DataRow second = new DataRow(data, () -> 1);
		assertEquals("Dupont", second.getValue("nom"));
		assertEquals("Martin", first.getValue("nom"));
		second.setValue("reference", "0002");
		assertEquals("0001", first.getValue("reference"));
		assertEquals("0002", second.getValue("reference"));
		assertEquals("ID;nom;reference\n1;Martin;0001\n2;Dupont;0002\n", Files.readString(file));
	}

	@Test
	void ambiguousOrEmptyInputCannotOverwriteTheFirstRow() throws IOException {
		Path file = directory.resolve("ContratTest.csv");
		for (String source : new String[] {"", "ID;nom\n", "ID;nom\n1;Martin\n2;Dupont\n"}) {
			Files.writeString(file, source);
			DataRow jdd = DataFiles.csv(file, ';').currentRow();
			checkError(file, () -> jdd.getValue("nom"));
			checkError(file, () -> jdd.setValue("nom", "X"));
			assertEquals(source, Files.readString(file));
		}
	}

	@Test
	void missingColumnNamesFileAndHeaderForBothOperations() throws IOException {
		Path file = directory.resolve("ContratTest.csv");
		Files.writeString(file, "ID;nom\n1;Martin\n");
		DataRow jdd = DataFiles.csv(file, ';').currentRow();
		assertTrue(checkError(file, () -> jdd.getValue("ville")).contains("ville"));
		assertTrue(checkError(file, () -> jdd.setValue("ville", "Paris")).contains("ville"));
	}

	private static String checkError(Path file, org.junit.jupiter.api.function.Executable action) {
		String message = assertThrows(DataFileException.class, action).getMessage();
		assertTrue(message.contains(file.getFileName().toString()));
		return message;
	}
}
