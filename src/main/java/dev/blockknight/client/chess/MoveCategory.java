package dev.blockknight.client.chess;

/** Original compact textual badges; color families chosen for readability. */
public enum MoveCategory {
    BRILLIANT("Brilliant","Блестящий","BR",0x28BBA3,"Возможная обоснованная жертва. Метка эвристическая."),
    GREAT("Great","Великолепный","GR",0x779FC5,"Критически важный ход по сравнению с альтернативами."),
    BEST("Best","Лучший","B",0x88BA50,"Лучший или практически равный лучшему вариант по движку."),
    EXCELLENT("Excellent","Отличный","EX",0x9ABF63,"Незначительная потеря ожидаемого результата."),
    GOOD("Good","Хороший","G",0x79965B,"Добротный ход, существовали более сильные варианты."),
    BOOK("Book","Теория","BK",0xCDA17D,"Ход присутствует в небольшой встроенной книге дебютов."),
    FORCED("Forced","Вынужденный","F",0x91AA84,"В позиции имеется только один легальный ход."),
    INACCURACY("Inaccuracy","Неточность","IN",0xFFD02E,"Небольшое ухудшение ожидаемого результата."),
    MISTAKE("Mistake","Ошибка","ER",0xFFA457,"Существенная потеря ожидаемого результата."),
    MISS("Miss","Упущение","M",0xFF7973,"Не использована обнаруженная возможность получить преимущество."),
    MISSED_WIN("Missed Win","Упущенная победа","MW",0xD8A911,"Упущен найденный форсированный мат или решающий выигрыш."),
    BLUNDER("Blunder","Зевок","BL",0xFF3D32,"Большая потеря ожидаемого результата.");
    public final String label,russian,badge,meaning;
    public final int color;
    MoveCategory(String label,String russian,String badge,int color,String meaning){
        this.label=label;this.russian=russian;this.badge=badge;this.color=0xFF000000|color;this.meaning=meaning;
    }
}
