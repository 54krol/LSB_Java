package lsb.controller;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import lsb.EmbedResult;
import lsb.SteganographyException;
import lsb.service.ImageService;
import lsb.service.LsbSteganographyService;
import lsb.view.MainView;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Обрабатывает действия пользователя. */
public class MainController {
    private static final Logger LOGGER =
            LogManager.getLogger(MainController.class);
    private final Stage stage;
    private final MainView view;
    private final ImageService imageService = new ImageService();
    private final LsbSteganographyService lsbService =
            new LsbSteganographyService();
    private BufferedImage originalImage;
    private BufferedImage stegoImage;
    private Path originalPath;

    /** Подключает обработчики окна. */
    public MainController(Stage stage, MainView view) {
        this.stage = stage;
        this.view = view;
        view.getChooseInputButton()
                .setOnAction(e -> chooseInputImage());
        view.getChooseOutputButton()
                .setOnAction(e -> chooseOutputImage());
        view.getEmbedButton().setOnAction(e -> embedAndSave());
        view.getMessageArea().textProperty().addListener(
                (obs, oldText, newText) -> updateCapacity());
        view.getLsbOnlyCheckBox().selectedProperty().addListener(
                (obs, oldValue, newValue) -> changePreview());
    }

    /** Открывает диалог выбора BMP. */
    private void chooseInputImage() {
        try {
            File file = createBmpChooser("Выберите исходный BMP")
                    .showOpenDialog(stage);
            if (file == null) {
                return;
            }
            loadOriginal(file.toPath());
        } catch (Exception e) {
            showError("Ошибка открытия", e);
        }
    }

    /** Загружает выбранный BMP и сбрасывает предыдущий результат. */
    private void loadOriginal(Path path) throws SteganographyException {
        BufferedImage image = imageService.loadBmp(path);
        originalPath = path.toAbsolutePath();
        originalImage = image;
        stegoImage = null;
        view.setInputPath(originalPath.toString());
        view.setOutputPath(imageService
                .createDefaultOutputPath(originalPath).toString());
        refreshPreviews();
        updateCapacity();
        view.setStatusText("Изображение загружено");
        LOGGER.info("Открыт BMP {}", originalPath);
    }

    /** Запрашивает путь сохранения. */
    private void chooseOutputImage() {
        try {
            File file = createBmpChooser("Куда сохранить BMP")
                    .showSaveDialog(stage);
            if (file != null) {
                view.setOutputPath(imageService
                        .ensureBmpExtension(file.toPath())
                        .toAbsolutePath().toString());
            }
        } catch (Exception e) {
            showError("Ошибка выбора пути", e);
        }
    }

    /** Проверяет ввод, встраивает текст и сохраняет результат. */
    private void embedAndSave() {
        try {
            requireReady();
            Path output = imageService.ensureBmpExtension(
                    Path.of(view.getOutputPath()));
            if (!confirmOverwrite(output)) {
                return;
            }
            EmbedResult result = lsbService.embed(
                    originalImage, view.getMessage());
            imageService.saveBmp(result.getStegoImage(), output);
            stegoImage = result.getStegoImage();
            refreshPreviews();
            showSuccess(result, output);
        } catch (Exception e) {
            showError("Ошибка встраивания", e);
        }
    }

    /** Проверяет обязательные данные перед встраиванием. */
    private void requireReady() {
        if (originalImage == null) {
            throw new IllegalStateException(
                    "Сначала выберите изображение.");
        }
        if (view.getOutputPath().isBlank()) {
            throw new IllegalStateException(
                    "Не выбран выходной файл.");
        }
    }

    /** Запрашивает согласие при замене исходного файла. */
    private boolean confirmOverwrite(Path output)
            throws IOException {
        Path target = output.toAbsolutePath().normalize();
        boolean same = target.equals(originalPath.normalize());
        if (!same && Files.exists(target)) {
            same = Files.isSameFile(target, originalPath);
        }
        if (!same) {
            return true;
        }
        Alert question = new Alert(Alert.AlertType.CONFIRMATION,
                "Перезаписать исходный BMP?");
        return question.showAndWait()
                .filter(ButtonType.OK::equals).isPresent();
    }

    /** Переключает режим просмотра с обработкой ошибки. */
    private void changePreview() {
        try {
            refreshPreviews();
        } catch (Exception e) {
            showError("Ошибка отображения", e);
        }
    }

    /** Обновляет оригинал и результат в выбранном режиме. */
    private void refreshPreviews() throws SteganographyException {
        if (originalImage == null) {
            return;
        }
        view.showOriginalImage(imageService.toFxImage(
                previewImage(originalImage)));
        if (stegoImage == null) {
            view.clearStegoImage();
        } else {
            view.showStegoImage(imageService.toFxImage(
                    previewImage(stegoImage)));
        }
    }
    /** Выбирает обычные RGB или видимое представление LSB. */
    private BufferedImage previewImage(BufferedImage image)
            throws SteganographyException {
        return view.getLsbOnlyCheckBox().isSelected()
                ? lsbService.createLsbImage(image) : image;
    }

    /** Показывает размер UTF-8 сообщения и вместимость BMP. */
    private void updateCapacity() {
        if (originalImage == null) {
            view.setCapacityText("Сначала выберите BMP");
            return;
        }
        int bytes = view.getMessage()
                .getBytes(StandardCharsets.UTF_8).length;
        view.setCapacityText("Текст: " + bytes + " байт / "
                + lsbService.capacityBytes(originalImage));
    }

    /** Сообщает об успешном сохранении. */
    private void showSuccess(EmbedResult result, Path output) {
        view.setStatusText("Сохранено: " + result.getMessageBytes()
                + " байт, изменено каналов: "
                + result.getChangedChannels());
        LOGGER.info("Сохранён BMP {}, текст {} байт",
                output, result.getMessageBytes());
        Alert alert = new Alert(Alert.AlertType.INFORMATION,
                "Текст встроен, BMP сохранён.");
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    /** Создаёт файловый диалог с фильтром BMP. */
    private FileChooser createBmpChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(
                        "BMP (*.bmp)", "*.bmp", "*.BMP"));
        return chooser;
    }

    /** Показывает ошибку и пишет её в журнал. */
    private void showError(String title, Exception e) {
        LOGGER.error(title, e);
        String message = e.getMessage() == null
                ? "Операция не выполнена." : e.getMessage();
        view.setStatusText(message);
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
