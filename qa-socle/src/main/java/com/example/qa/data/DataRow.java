package com.example.qa.data;

import java.util.function.IntSupplier;

/**
 * Vue d’une ligne de données pour le scénario. La lecture et l’écriture utilisent
 * les mêmes en-têtes et portent sur la même ligne, sans déplacement implicite.
 */
public final class DataRow {
	private final DataFileManager data;
	private final IntSupplier currentIndex;

	DataRow(DataFileManager data, IntSupplier currentIndex) {
		this.data = data;
		this.currentIndex = currentIndex;
	}

	/**
	 * @param column en-tête exact de la colonne
	 * @return valeur littérale, ou chaîne vide pour une cellule vide
	 * @throws DataFileException si la ligne ou la colonne est introuvable ou ambiguë
	 */
	public String getValue(String column) {
		return data.getValue(currentIndex.getAsInt(), column);
	}

	/**
	 * Enregistre la valeur dans la ligne courante et la rend immédiatement lisible.
	 * @param column en-tête exact de la colonne
	 * @param value valeur littérale, chaîne vide pour vider la cellule
	 * @throws DataFileException si la cellule est indéterminée ou l’écriture impossible
	 */
	public void setValue(String column, String value) {
		data.setValue(currentIndex.getAsInt(), column, value);
	}
}
