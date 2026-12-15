package com.example.qa.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CsvAccessTest {
	@TempDir Path directory;

	private Path input() throws IOException {
		return Files.writeString(directory.resolve("Prospect.csv"), "\ufeffID;nom;reference\n1;Dupont;0001\n2;Martin\n");
	}

	@Test
	void oneReadPerInstanceAndNoSharedMutableRows() throws IOException {
		Path file = input();
		var data = DataFiles.csv(file, ';');
		assertEquals("Dupont", data.getValue(0, "nom"));
		Files.delete(file);
		data.readRows().get(0).put("nom", "modification externe");
		assertEquals("Dupont", data.readRows("ignoré").get(0).get("nom"));
		assertEquals("Martin", data.getValue(1, "nom"));
		assertThrows(DataFileException.class, () -> DataFiles.csv(file, ';').getValue(0, "nom"));
	}

	@Test
	void setValuePreservesLiteralValuesAndOtherRows() throws IOException {
		Path file = input();
		var data = DataFiles.csv(file, ';');
		String reference = "Zéro; \"été\"\nsuite";
		data.setValue(1, "reference", reference);
		data.setValue(0, "nom", "");
		assertEquals(reference, data.getValue(1, "reference"));
		assertEquals("0001", data.getValue(0, "reference"));
		assertEquals("", data.getValue(0, "nom"));
		assertEquals(data.readRows(), DataFiles.csv(file, ';').readRows());
		assertTrue(Files.readString(file).startsWith("\ufeffID;nom;reference\n"));
	}

	@Test
	void readAndWriteErrorsNameTheMissingHeaderAndFile() throws IOException {
		Path file = input();
		String original = Files.readString(file);
		var data = DataFiles.csv(file, ';');
		for (DataFileException error : List.of(
				assertThrows(DataFileException.class, () -> data.getValue(0, "ville")),
				assertThrows(DataFileException.class, () -> data.setValue(0, "ville", "Paris")))) {
			assertTrue(error.getMessage().contains("ville"));
			assertTrue(error.getMessage().contains("Prospect.csv"));
		}
		assertThrows(DataFileException.class, () -> data.setValue(-1, "nom", "X"));
		assertThrows(DataFileException.class, () -> data.setValue(2, "nom", "X"));
		assertThrows(DataFileException.class, () -> data.setValue(0, "nom", null));
		assertEquals(original, Files.readString(file));
	}

	@Test
	void failedWriteDoesNotChangeMemory() throws IOException {
		Path file = input();
		var data = DataFiles.csv(file, ';');
		assertEquals("Dupont", data.getValue(0, "nom"));
		Files.delete(file);
		Files.createDirectory(file);
		Files.createFile(file.resolve("temoin"));
		assertThrows(DataFileException.class, () -> data.setValue(0, "nom", "X"));
		assertEquals("Dupont", data.getValue(0, "nom"));
		try (var children = Files.list(directory)) {
			assertEquals(List.of(file), children.toList());
		}
	}

	@Test
	void writeRowsReplacesPreviouslyLoadedTable() throws IOException {
		Path file = input();
		var data = DataFiles.csv(file, ';');
		assertEquals(2, data.readRows().size());
		data.writeRows(List.of(Map.of("valeur", "j+0")));
		assertEquals("j+0", data.getValue(0, "valeur"));
		assertEquals(data.readRows(), DataFiles.csv(file, ';').readRows());
		assertThrows(DataFileException.class, () -> data.getValue(0, "nom"));
	}

	@Test
	void existingPosixPermissionsSurviveUpdate() throws IOException {
		Path file = input();
		assumeTrue(Files.getFileAttributeView(file, PosixFileAttributeView.class) != null);
		var permissions = PosixFilePermissions.fromString("rw-r-----");
		Files.setPosixFilePermissions(file, permissions);
		DataFiles.csv(file, ';').setValue(0, "nom", "Martin");
		assertEquals(permissions, Files.getPosixFilePermissions(file));
	}
}
