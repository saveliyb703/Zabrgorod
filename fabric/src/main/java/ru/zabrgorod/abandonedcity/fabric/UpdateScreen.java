package ru.zabrgorod.abandonedcity.fabric;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class UpdateScreen extends Screen {
    private final UpdateChecker.Release release;
    private final String status;
    private final boolean waitingForCheck;
    private boolean downloading;

    public UpdateScreen(UpdateChecker.Release release) {
        this(release, null, false);
    }

    public UpdateScreen(UpdateChecker.Release release, String status) {
        this(release, status, false);
    }

    private UpdateScreen(UpdateChecker.Release release, String status, boolean waitingForCheck) {
        super(Component.literal("Abandoned City — обновление"));
        this.release = release;
        this.status = status;
        this.waitingForCheck = waitingForCheck;
    }

    static UpdateScreen checking() {
        return new UpdateScreen(null, "Проверяем наличие обновлений...", true);
    }

    boolean isWaitingForCheck() {
        return waitingForCheck;
    }

    @Override
    protected void init() {
        int center = this.width / 2;
        int y = this.height / 2 + 28;
        if (status == null && release != null) {
            addRenderableWidget(Button.builder(Component.literal("Обновить"), button -> {
                if (downloading) return;
                downloading = true;
                UpdateChecker.downloadAndSchedule(Minecraft.getInstance(), release);
                Minecraft.getInstance().setScreen(new UpdateScreen(release,
                        "Скачиваем обновление в фоновом режиме..."));
            }).bounds(center - 105, y, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Позже"), button ->
                    Minecraft.getInstance().setScreen(null))
                    .bounds(center + 5, y, 100, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal(waitingForCheck ? "Скрыть" : "Продолжить игру"), button ->
                    Minecraft.getInstance().setScreen(null))
                    .bounds(center - 75, y + 22, 150, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xD0101010);
        int center = this.width / 2;
        graphics.drawCenteredString(this.font, "Abandoned City", center, this.height / 2 - 48, 0xFFFFFF);
        if (status == null && release != null) {
            graphics.drawCenteredString(this.font, "Доступна новая версия: " + release.tag(),
                    center, this.height / 2 - 24, 0x55FF55);
            graphics.drawCenteredString(this.font, "Скачать её сейчас? Игра продолжится после загрузки.",
                    center, this.height / 2 - 8, 0xFFFFFF);
        } else if (status != null) {
            graphics.drawCenteredString(this.font, status, center, this.height / 2 - 18, 0xFFFFFF);
            if (status.startsWith("Файл проверен и скачан.")) {
                graphics.drawCenteredString(this.font, "Новая версия вступит в силу после перезапуска Minecraft.",
                        center, this.height / 2 + 2, 0xAAAAAA);
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
