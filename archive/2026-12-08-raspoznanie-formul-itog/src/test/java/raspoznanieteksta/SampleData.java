package raspoznanieteksta;

import java.io.File;

/** Доступ к базе приложения из тестов. */
final class SampleData {
    private SampleData() {}

    /**
     * Синтетическая база из репозитория (data/samples.dat) или null, если она
     * не сгенерирована. «Мои» образцы не подгружаются намеренно: это личные
     * данные пользователя, результат теста не должен от них зависеть.
     */
    static RecognitionEngine loadSyntheticBase() throws Exception {
        File base = new File("data/samples.dat");
        if (!base.exists()) return null;
        RecognitionEngine store = new RecognitionEngine();
        store.load(base);
        return store;
    }
}
