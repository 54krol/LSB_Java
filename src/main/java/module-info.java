/** Описывает модуль приложения и его зависимости. */
module lsb.bmp {
    requires java.desktop;
    requires javafx.controls;
    requires javafx.swing;
    requires org.apache.logging.log4j;

    exports lsb to javafx.graphics;
}
