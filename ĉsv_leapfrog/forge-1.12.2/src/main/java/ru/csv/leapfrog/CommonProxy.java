package ru.csv.leapfrog;

/** Серверная (и общая) сторона. Клиентские классы сюда не попадают. */
public class CommonProxy {
    public void preInit() {
    }

    public void init() {
    }

    /** Выполнить в главном потоке клиента. На сервере ничего не делает. */
    public void runOnClient(Runnable r) {
    }
}
