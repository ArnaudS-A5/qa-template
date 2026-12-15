package com.example.qa.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataFilesTest {
	@TempDir Path directory;

	@Test
	void csvAvecBomSeparateurEtCellulesManquantes() throws IOException {
		Path file = directory.resolve("test.csv");
		Files.writeString(file, "\ufeffid;texte\r\n1;\"a;b\"\r\n2");
		var data = DataFiles.csv(file, ';');
		assertEquals("a;b", data.getValue(0, "texte"));
		assertEquals("", data.getValue(1, "texte"));
		assertThrows(DataFileException.class, () -> data.getValue(0, "absent"));
		assertThrows(DataFileException.class, () -> data.getValue(2, "id"));
	}

	@Test
	void refuseLesDonneesInvalides() throws IOException {
		Path file = directory.resolve("test.csv");
		var data = DataFiles.csv(file);
		assertNotNull(assertThrows(DataFileException.class, data::readRows).getCause());
		for (String invalid : List.of("a,a", "a,", "a\n1,2", "a\n\"incomplet")) {
			Files.writeString(file, invalid);
			assertThrows(DataFileException.class, data::readRows);
		}
	}

	@Test
	void conserveLeChiffrementEtLesAutresFeuilles() {
		Path file = directory.resolve("jeu.xlsx");
		assertThrows(DataFileException.class, () -> DataFiles.excel(file, null));
		assertThrows(DataFileException.class, () -> DataFiles.excel(file, " "));
		var data = DataFiles.excel(file, "test-fixture");
		data.writeRows("Clients", List.of(Map.of("nom", "Martin")));
		data.writeRows("Comptes", List.of(Map.of("id", "001")));
		data.writeRows(List.of(Map.of("nom", "Dupont")));
		assertEquals("Dupont", data.getValue(0, "nom"));
		data.setValue(0, "nom", "Bernard");
		assertEquals("Bernard", DataFiles.excel(file, "test-fixture").getValue(0, "nom"));
		assertEquals("001", data.readRows("Comptes").get(0).get("id"));
		assertThrows(DataFileException.class, () -> data.readRows("Inconnue"));
		assertNotNull(assertThrows(DataFileException.class, DataFiles.excel(file)::readRows).getCause());
		assertThrows(DataFileException.class, DataFiles.excel(file, "incorrect")::readRows);
	}
}
