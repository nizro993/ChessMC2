package dev.chessmc.client.chess;

/** ChessMC move labels. Each category has its own round icon texture. */
public enum MoveCategory {
    BRILLIANT("Brilliant","Блестящий","BR",0x28BBA3,"Сильная жертва, которую подтверждает продолжение."),
    GREAT("Great","Великолепный","GR",0x779FC5,"Очень важный ход в этой позиции."),
    BEST("Best","Лучший","B",0x88BA50,"Лучший ход из найденных движком."),
    EXCELLENT("Excellent","Отличный","EX",0x9ABF63,"Почти не уступает лучшему варианту."),
    GOOD("Good","Хороший","G",0x79965B,"Хороший ход, но был вариант сильнее."),
    BOOK("Book","Теория","BK",0xCDA17D,"Ход из встроенной дебютной книги."),
    FORCED("Forced","Вынужденный","F",0x91AA84,"В позиции был только один легальный ход."),
    INACCURACY("Inaccuracy","Неточность","IN",0xFFD02E,"Немного ухудшает позицию."),
    MISTAKE("Mistake","Ошибка","ER",0xFFA457,"Заметно ухудшает позицию."),
    MISS("Miss","Упущение","M",0xFF7973,"Не использован хороший шанс."),
    MISSED_WIN("Missed Win","Упущенная победа","MW",0xD8A911,"Упущена возможность выиграть или поставить мат."),
    BLUNDER("Blunder","Зевок","BL",0xFF3D32,"Сильно ухудшает позицию или отдаёт материал.");
    public final String label,russian,badge,meaning;
    public final int color;
    MoveCategory(String label,String russian,String badge,int color,String meaning){
        this.label=label;this.russian=russian;this.badge=badge;this.color=0xFF000000|color;this.meaning=meaning;
    }
}
