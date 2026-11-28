package lsb;

/** Ошибка при работе со стеганографией или BMP. */
public class SteganographyException extends Exception {

    /** Создает исключение с сообщением для пользователя. */
    public SteganographyException(String message) {
        super(message);
    }

    /** Создаёт исключение с сохранением исходной причины. */
    public SteganographyException(String message, Throwable cause) {
        super(message, cause);
    }
}
