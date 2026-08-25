package com.example.fitlink.nutrition.model;

/**
 * How a portion is measured. A closed set rather than free text: "2 cups" and
 * "2 كوب" are the same portion, and only an enum lets the Arabic UI render it
 * in Arabic while the coach still reads it in English.
 */
public enum PortionUnit {
    GRAM,
    ML,
    PIECE,
    SERVING,
    CUP,
    TBSP,
    TSP,
    OZ
}
