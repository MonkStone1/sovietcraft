package ru.sovietcraft.city;

import java.util.HashMap;
import java.util.Map;

/** Кириллический и латинский пиксельный шрифт 3×5 для объёмных вывесок. */
public final class Font3x5 {
    private static final Map<Character, int[]> FONT = Map.copyOf(buildFont());

    private static Map<Character, int[]> buildFont() {
        Map<Character, int[]> font = new HashMap<>();
        // Каждая буква — 5 строк, каждая строка — 3 бита (bit2=левый, bit0=правый).
        put(font, 'А', new int[]{2,5,7,5,5});
        put(font, 'Б', new int[]{7,4,7,5,7});
        put(font, 'В', new int[]{6,5,6,5,6});
        put(font, 'Г', new int[]{7,4,4,4,4});
        put(font, 'Д', new int[]{7,5,5,5,7});
        put(font, 'Е', new int[]{7,4,7,4,7});
        put(font, 'Ё', new int[]{7,4,7,4,7});
        put(font, 'Ж', new int[]{5,5,7,5,5});
        put(font, 'З', new int[]{6,1,2,1,6});
        put(font, 'И', new int[]{5,6,5,3,5});
        put(font, 'Й', new int[]{5,6,5,3,5});
        put(font, 'К', new int[]{5,5,6,5,5});
        put(font, 'Л', new int[]{2,5,5,5,5});
        put(font, 'М', new int[]{5,7,7,5,5});
        put(font, 'Н', new int[]{5,5,7,5,5});
        put(font, 'О', new int[]{2,5,5,5,2});
        put(font, 'П', new int[]{7,5,5,5,5});
        put(font, 'Р', new int[]{6,5,6,4,4});
        put(font, 'С', new int[]{2,4,4,4,2});
        put(font, 'Т', new int[]{7,2,2,2,2});
        put(font, 'У', new int[]{5,5,2,2,2});
        put(font, 'Ф', new int[]{2,5,7,5,2});
        put(font, 'Х', new int[]{5,5,2,5,5});
        put(font, 'Ц', new int[]{5,5,5,5,7});
        put(font, 'Ч', new int[]{5,5,7,1,1});
        put(font, 'Ш', new int[]{5,5,5,5,7});
        put(font, 'Щ', new int[]{5,5,5,5,7});
        put(font, 'Ъ', new int[]{6,4,6,5,6});
        put(font, 'Ы', new int[]{5,5,6,5,6});
        put(font, 'Ь', new int[]{4,4,6,5,6});
        put(font, 'Э', new int[]{7,1,7,1,7});
        put(font, 'Ю', new int[]{5,3,6,3,5});
        put(font, 'Я', new int[]{6,5,6,5,5});
        // цифры
        put(font, '0', new int[]{2,5,5,5,2});
        put(font, '1', new int[]{2,6,2,2,7});
        put(font, '2', new int[]{6,1,2,4,7});
        put(font, '3', new int[]{7,1,3,1,7});
        put(font, '4', new int[]{5,5,7,1,1});
        put(font, '5', new int[]{7,4,7,1,7});
        put(font, '6', new int[]{2,4,7,5,2});
        put(font, '7', new int[]{7,1,2,2,2});
        put(font, '8', new int[]{2,5,2,5,2});
        put(font, '9', new int[]{2,5,3,1,2});
        put(font, ' ', new int[]{0,0,0,0,0});
        put(font, '-', new int[]{0,0,7,0,0});
        put(font, '—', new int[]{0,0,7,0,0});
        put(font, '№', new int[]{7,5,7,5,7});
        put(font, '«', new int[]{2,1,1,1,2});
        put(font, '»', new int[]{1,2,2,2,1});
        // латиница на всякий
        for (char c='A'; c<='Z'; c++) if (!font.containsKey(c)) font.put(c, new int[]{7,5,7,5,5});
        for (char c='0'; c<='9'; c++) if (!font.containsKey(c)) font.put(c, font.get('0'));
        return font;
    }

    private Font3x5() { }

    private static void put(Map<Character, int[]> font, char ch, int[] rows) {
        font.put(ch, rows);
        font.put(Character.toLowerCase(ch), rows);
    }

    /** Возвращает ширину строки по той же сетке и с теми же межбуквенными зазорами. */
    public static int textWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            width += ch == ' ' ? 2 : 3;
            if (i < text.length() - 1) width += 1;
        }
        return width;
    }

    /** Возвращает пять битовых строк символа; результат можно изменять без влияния на шрифт. */
    public static int[] rows(char character) {
        int[] rows = FONT.get(character);
        return rows == null ? null : rows.clone();
    }

    /** Проверяет, определён ли глиф для символа после приведения к верхнему регистру. */
    public static boolean hasGlyph(char character) {
        return FONT.containsKey(Character.toUpperCase(character));
    }

    /** Проверяет, что каждый непустой символ строки имеет глиф. */
    public static boolean supports(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (!hasGlyph(text.charAt(i))) return false;
        }
        return true;
    }
}
