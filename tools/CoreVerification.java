import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import lsb.EmbedResult;
import lsb.SteganographyException;
import lsb.service.LsbSteganographyService;

/** Автоматическая проверка алгоритма LSB. */
public class CoreVerification {

    /** Запускает десять групп проверок. */
    public static void main(String[] args) throws Exception {
        LsbSteganographyService s =
                new LsbSteganographyService();
        BufferedImage source = image(320, 220);
        int[] before = source.getRGB(
                0, 0, 320, 220, null, 0, 320);
        String text = "Привет! Проверка LSB: 123 ☺";
        EmbedResult result = s.embed(source, text);
        BufferedImage stego = result.getStegoImage();

        for (String value : new String[]{"", "abc", "Текст", "🙂"}) {
            check(value.equals(s.extract(s.embed(source, value)
                    .getStegoImage())), "UTF-8 text after embedding and extraction");
        }
        pass(1, "UTF-8, empty and Unicode messages");
        check(Arrays.equals(before, source.getRGB(
                0, 0, 320, 220, null, 0, 320)), "source changed");
        pass(2, "source is not modified");

        long changed = 0;
        BufferedImage plane = s.createLsbImage(stego);
        for (int y = 0; y < 220; y++) {
            for (int x = 0; x < 320; x++) {
                for (int shift : new int[]{16, 8, 0}) {
                    int a = (source.getRGB(x, y) >>> shift) & 255;
                    int b = (stego.getRGB(x, y) >>> shift) & 255;
                    check((a & 254) == (b & 254), "upper bits");
                    int mask = (result.getChangedBitsMask()
                            .getRGB(x, y) >>> shift) & 255;
                    check(mask == (a == b ? 0 : 255), "mask");
                    changed += a == b ? 0 : 1;
                    int expected = (b & 1) * 255;
                    check(((plane.getRGB(x, y) >>> shift) & 255)
                            == expected, "LSB preview");
                }
            }
        }
        pass(3, "upper seven bits are preserved");
        check(changed == result.getChangedChannels(), "counter");
        pass(4, "mask and changed-channel count agree");
        pass(5, "LSB preview matches the stored bits");

        BufferedImage small = image(20, 20);
        check(s.capacityBytes(small) == 146, "capacity");
        String boundary = "x".repeat(146);
        check(boundary.equals(s.extract(s.embed(small, boundary)
                .getStegoImage())), "exact capacity");
        pass(6, "146-byte capacity boundary");
        expectError(() -> s.embed(small, "x".repeat(147)));
        pass(7, "147-byte message is rejected");
        expectError(() -> s.embed(image(2, 2), ""));
        expectError(() -> s.embed(null, "x"));
        expectError(() -> s.embed(source, null));
        pass(8, "small image and missing inputs are rejected");

        BufferedImage invalid = image(20, 20);
        for (int y = 0; y < 20; y++) {
            for (int x = 0; x < 20; x++) {
                invalid.setRGB(x, y, 0xFFFFFF);
            }
        }
        expectError(() -> s.extract(invalid));
        pass(9, "invalid length is rejected");

        Path file = Files.createTempFile("lsb-core-", ".bmp");
        try {
            check(ImageIO.write(stego, "bmp", file.toFile()),
                    "BMP writer");
            check(text.equals(s.extract(ImageIO.read(file.toFile()))),
                    "UTF-8 text after writing and reading BMP");
        } finally {
            Files.deleteIfExists(file);
        }
        pass(10, "BMP write/read keeps the UTF-8 text");
        System.out.println("PASSED=10 FAILED=0");
        System.out.println("CAPACITY=" + s.capacityBytes(source));
        System.out.println("MESSAGE_BYTES=" + result.getMessageBytes());
        System.out.println("CHANGED_CHANNELS=" + changed);
    }

    /** Создаёт тестовое RGB-изображение. */
    private static BufferedImage image(int width, int height) {
        BufferedImage image = new BufferedImage(width, height,
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, (((x * 3 + y) & 255) << 16)
                        | (((x + y * 5) & 255) << 8)
                        | ((x * 7 + y * 11) & 255));
            }
        }
        return image;
    }

    /** Завершает проверку при ошибке. */
    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
    /** Проверяет, что возникло ожидаемое исключение. */
    private static void expectError(CheckedAction action)
            throws Exception {
        try {
            action.run();
        } catch (SteganographyException expected) {
            return;
        }
        throw new AssertionError("Expected SteganographyException");
    }
    /** Выводит номер пройденной проверки. */
    private static void pass(int number, String label) {
        System.out.println("PASS " + number + ": " + label);
    }
    /** Действие, которое может вызвать исключение. */
    private interface CheckedAction {
        /** Выполняет проверяемое действие. */
        void run() throws Exception;
    }
}
