package com.example.qa.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.List;
import java.util.Map;

/**
 * Code <b>commun</b> aux gestionnaires de données (interne, D15). Porte ce qui ne dépend pas du format :
 * mapping en {@code List<Map<String,String>>}, gestion des en-têtes, validation des colonnes, accès
 * ciblé. Les sous-classes {@code ExcelFileReaderWriter} (POI) et {@code CsvFileReaderWriter} (texte)
 * ne fournissent que la <b>lecture/écriture brute</b> propre à leur format.
 *
 * <p>Patron de conception : {@link #readRows()} / {@link #getValue(int, String)} sont implémentés ici
 * en s'appuyant sur les primitives abstraites {@link #readRawRows(String)} /
 * {@link #writeRawRows(String, List)} que chaque format précise.
 *
 */
abstract sealed class AbstractDataFileManager implements DataFileManager
		permits CsvFileReaderWriter, ExcelFileReaderWriter {

	@Override
	public List<Map<String, String>> readRows() {
		return readRows(null);
	}

	@Override
	public List<Map<String, String>> readRows(String source) {
		List<List<String>> raw = readRawRows(source);
		if (raw.isEmpty()) return List.of();
		List<String> headers = raw.get(0);
		validateHeaders(headers);
		List<Map<String, String>> rows = new ArrayList<>();
		for (int i = 1; i < raw.size(); i++) {
			List<String> cells = raw.get(i);
			if (cells.size() > headers.size()) {
				throw new DataFileException("Colonnes sans en-tête à la ligne " + (i + 1));
			}
			Map<String, String> row = new LinkedHashMap<>();
			for (int j = 0; j < headers.size(); j++) {
				row.put(headers.get(j), j < cells.size() ? cells.get(j) : "");
			}
			rows.add(row);
		}
		return rows;
	}

	private static void validateHeaders(List<String> headers) {
		if (headers.isEmpty() || headers.stream().anyMatch(h -> h == null || h.isBlank())
				|| headers.stream().distinct().count() != headers.size()) {
			throw new DataFileException("En-têtes absents, vides ou en double");
		}
	}

	@Override
	public String getValue(int rowIndex, String column) {
		List<Map<String, String>> rows = readRows();
		if (rowIndex < 0 || rowIndex >= rows.size()) {
			throw new DataFileException("Index hors limites : " + rowIndex);
		}
		String value = rows.get(rowIndex).get(column);
		if (value == null) throw new DataFileException("Colonne inconnue : " + column);
		return value;
	}

	@Override
	public void writeRows(List<Map<String, String>> rows) {
		writeRows(null, rows);
	}

	@Override
	public void writeRows(String source, List<Map<String, String>> rows) {
		if (rows == null || rows.stream().anyMatch(Objects::isNull)) {
			throw new DataFileException("Jeu de données ou ligne null");
		}
		var keys = new LinkedHashSet<String>();
		rows.forEach(row -> keys.addAll(row.keySet()));
		List<List<String>> raw = new ArrayList<>();
		if (!rows.isEmpty()) {
			List<String> headers = new ArrayList<>(keys);
			validateHeaders(headers);
			raw.add(headers);
			for (var row : rows) {
				raw.add(headers.stream().map(h -> Objects.toString(row.get(h), "")).toList());
			}
		}
		writeRawRows(source, raw);
	}

	protected abstract List<List<String>> readRawRows(String source);

	protected abstract void writeRawRows(String source, List<List<String>> rows);
}
