package lsb.service;

import lsb.EmbedResult;
import lsb.SteganographyException;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Встраивание текста и отображение младших битов RGB. */
public class LsbSteganographyService {
    private static final int LENGTH_BITS = 32;
    private static final int CHANNELS = 3;
    private static final int MAX_BYTES =
            (Integer.MAX_VALUE - LENGTH_BITS) / 8;

    /** Встраивает текст UTF-8 в копию изображения. */
    public EmbedResult embed(BufferedImage source, String text)
            throws SteganographyException {
        validateInput(source, text);
        byte[] message = text.getBytes(StandardCharsets.UTF_8);
        validateCapacity(source, message.length);
        BufferedImage result = copyImage(source);
        BufferedImage mask = newRgbImage(source);
        long changed = writePayload(result, mask, message);
        return new EmbedResult(
                result, mask, message.length, changed);
    }

    /** Проверяет наличие изображения и строки сообщения. */
    private void validateInput(BufferedImage source, String text)
            throws SteganographyException {
        if (source == null) {
            throw new SteganographyException(
                    "Изображение не выбрано.");
        }
        if (text == null) {
            throw new SteganographyException(
                    "Сообщение не задано.");
        }
    }

    /** Проверяет вместимость до создания результата. */
    private void validateCapacity(BufferedImage source, int bytes)
            throws SteganographyException {
        long need = LENGTH_BITS + (long) bytes * 8;
        if (need > capacityBits(source) || bytes > MAX_BYTES) {
            throw new SteganographyException(
                    "Текст не помещается. Нужно " + need
                    + " бит; максимум текста: "
                    + capacityBytes(source) + " байт.");
        }
    }

    /** Записывает заголовок и текст. */
    private long writePayload(BufferedImage result,
            BufferedImage mask, byte[] message) {
        int totalBits = LENGTH_BITS + message.length * 8;
        int pixels = (totalBits - 1) / CHANNELS + 1;
        long changed = 0;
        for (int p = 0; p < pixels; p++) {
            int x = p % result.getWidth();
            int y = p / result.getWidth();
            changed += writePixel(result, mask, message,
                    p * CHANNELS, totalBits, x, y);
        }
        return changed;
    }

    /** Записывает до трёх битов и отмечает изменения пикселя. */
    private int writePixel(BufferedImage result,
            BufferedImage mask, byte[] message,
            int start, int totalBits, int x, int y) {
        int[] rgb = unpackRgb(result.getRGB(x, y));
        int maskColor = 0;
        int changed = 0;
        for (int c = 0; c < CHANNELS && start + c < totalBits;
                c++) {
            int before = rgb[c];
            rgb[c] = (before & 0xFE)
                    | getPayloadBit(message, start + c);
            if (before != rgb[c]) {
                changed++;
                maskColor |= 255 << (16 - c * 8);
            }
        }
        result.setRGB(x, y, packRgb(rgb));
        mask.setRGB(x, y, maskColor);
        return changed;
    }

    /** Восстанавливает текст по 32-битной длине сообщения. */
    public String extract(BufferedImage image)
            throws SteganographyException {
        if (image == null || capacityBits(image) < LENGTH_BITS) {
            throw new SteganographyException(
                    "Изображение слишком маленькое.");
        }
        int length = readLength(image);
        if (length < 0 || length > capacityBytes(image)) {
            throw new SteganographyException(
                    "Некорректная длина скрытого сообщения.");
        }
        byte[] message = new byte[length];
        for (int i = 0; i < length; i++) {
            message[i] = readByte(image, LENGTH_BITS + i * 8);
        }
        return new String(message, StandardCharsets.UTF_8);
    }

    /** Собирает длину из первых 32 младших битов. */
    private int readLength(BufferedImage image) {
        int length = 0;
        for (int i = 0; i < LENGTH_BITS; i++) {
            length = (length << 1) | readBit(image, i);
        }
        return length;
    }

    /** Считывает восемь битов, начиная с указанной позиции. */
    private byte readByte(BufferedImage image, int start) {
        int value = 0;
        for (int bit = 0; bit < 8; bit++) {
            value = (value << 1) | readBit(image, start + bit);
        }
        return (byte) value;
    }

    /** Возвращает младшие биты RGB в масштабе 0 или 255. */
    public BufferedImage createLsbImage(BufferedImage source)
            throws SteganographyException {
        if (source == null) {
            throw new SteganographyException(
                    "Изображение для просмотра не задано.");
        }
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(
                0, 0, width, height, null, 0, width);
        int[] plane = Arrays.stream(pixels)
                .map(this::lsbColor).toArray();
        BufferedImage result = newRgbImage(source);
        result.setRGB(0, 0, width, height, plane, 0, width);
        return result;
    }

    /** Переводит три младших бита в видимые RGB-компоненты. */
    private int lsbColor(int color) {
        int r = ((color >>> 16) & 1) * 255;
        int g = ((color >>> 8) & 1) * 255;
        int b = (color & 1) * 255;
        return (r << 16) | (g << 8) | b;
    }

    /** Возвращает допустимую длину текста в байтах UTF-8. */
    public int capacityBytes(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        long bytes = Math.max(0,
                (capacityBits(image) - LENGTH_BITS) / 8);
        return (int) Math.min(MAX_BYTES, bytes);
    }

    /** Возвращает очередной бит заголовка или текста. */
    private int getPayloadBit(byte[] message, int bitIndex) {
        if (bitIndex < LENGTH_BITS) {
            return (message.length >>> (31 - bitIndex)) & 1;
        }
        int messageBit = bitIndex - LENGTH_BITS;
        int byteIndex = messageBit / 8;
        int bitInByte = 7 - messageBit % 8;
        return ((message[byteIndex] & 0xFF) >>> bitInByte) & 1;
    }

    /** Читает один младший бит по порядковому номеру канала. */
    private int readBit(BufferedImage image, int bitIndex) {
        int pixel = bitIndex / CHANNELS;
        int[] rgb = unpackRgb(image.getRGB(
                pixel % image.getWidth(),
                pixel / image.getWidth()));
        return rgb[bitIndex % CHANNELS] & 1;
    }

    /** Считает доступные младшие биты. */
    private long capacityBits(BufferedImage image) {
        return (long) image.getWidth()
                * image.getHeight() * CHANNELS;
    }

    /** Создаёт пустое RGB-изображение того же размера. */
    private BufferedImage newRgbImage(BufferedImage source) {
        return new BufferedImage(source.getWidth(),
                source.getHeight(), BufferedImage.TYPE_INT_RGB);
    }

    /** Копирует значения RGB. */
    private BufferedImage copyImage(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(
                0, 0, width, height, null, 0, width);
        BufferedImage copy = newRgbImage(source);
        copy.setRGB(0, 0, width, height, pixels, 0, width);
        return copy;
    }

    /** Разбирает значение цвета на три компоненты RGB. */
    private int[] unpackRgb(int rgb) {
        return new int[]{(rgb >>> 16) & 0xFF,
                (rgb >>> 8) & 0xFF, rgb & 0xFF};
    }

    /** Собирает три компоненты RGB в одно значение цвета. */
    private int packRgb(int[] rgb) {
        return (rgb[0] << 16) | (rgb[1] << 8) | rgb[2];
    }
}
