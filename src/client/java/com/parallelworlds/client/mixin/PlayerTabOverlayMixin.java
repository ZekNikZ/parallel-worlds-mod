package com.parallelworlds.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.parallelworlds.client.SessionTabControls;
import com.parallelworlds.client.ConnectionManager;
import com.parallelworlds.client.SessionTabEntries;
import com.parallelworlds.client.SessionRosterHud;
import com.parallelworlds.network.RemotePlayerSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Unique private final Map<UUID, PlayerInfo> parallelworlds$entries = new HashMap<>();

    @Unique private final Scoreboard parallelworlds$displayBoard = parallelworlds$createDisplayBoard();

    @Unique
    private static Scoreboard parallelworlds$createDisplayBoard() {
        var board = new Scoreboard();
        var objective = board.addObjective("parallelworlds_tab", ObjectiveCriteria.DUMMY,
                Component.literal("Parallel Worlds"), ObjectiveCriteria.RenderType.INTEGER, false, null);
        board.setDisplayObjective(DisplaySlot.LIST, objective);
        return board;
    }

    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/scores/Scoreboard;getDisplayObjective(Lnet/minecraft/world/scores/DisplaySlot;)Lnet/minecraft/world/scores/Objective;"))
    private Objective parallelworlds$defaultListObjective(Objective existing) {
        if (existing != null || !SessionRosterHud.isActive(minecraft)) return existing;
        return parallelworlds$displayBoard.getDisplayObjective(DisplaySlot.LIST);
    }

    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean parallelworlds$keepListOpenDuringControls(boolean held) {
        return held || SessionRosterHud.controls(minecraft) != null;
    }

    @Inject(method = "extractContents", at = @At("HEAD"))
    private void parallelworlds$beginRows(CallbackInfo callback) {
        var controls = SessionRosterHud.controls(minecraft);
        if (controls != null) controls.beginRows();
    }

    @Inject(method = "extractContents", at = @At("RETURN"))
    private void parallelworlds$finishRows(GuiGraphicsExtractor graphics, int width, Scoreboard scoreboard,
                                          Objective objective, CallbackInfo callback) {
        var controls = SessionRosterHud.controls(minecraft);
        if (controls != null) controls.finishRows(graphics);
    }

    @ModifyExpressionValue(method = "extractContents", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I"))
    private int parallelworlds$reserveControlWidth(int width, @Local PlayerInfo info,
                                                    @Local(index = 5) List<PlayerInfo> listed,
                                                    @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
        boolean compact = SessionTabControls.compact(graphics.guiWidth(), listed.size());
        return SessionTabEntries.isRemote(info) ? width + SessionTabControls.rowWidth(compact) + 4 : width;
    }

    @WrapOperation(method = "extractContents", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractPingIcon(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIILnet/minecraft/client/multiplayer/PlayerInfo;)V"))
    private void parallelworlds$drawControlsAndPing(PlayerTabOverlay overlay, GuiGraphicsExtractor graphics,
                                                   int columnWidth, int left, int y, PlayerInfo info,
                                                   Operation<Void> original, @Local(index = 14) int scoreWidth,
                                                   @Local(index = 8) int nameWidth,
                                                   @Local(index = 13) boolean showFaces,
                                                   @Local(index = 10) int playerCount) {
        if (SessionTabEntries.isRemote(info)) {
            boolean compact = SessionTabControls.compact(graphics.guiWidth(), playerCount);
            int start = left + Math.min(nameWidth + (showFaces ? 9 : 0), columnWidth - scoreWidth - 13)
                    - SessionTabControls.rowWidth(compact);
            var id = info.getProfile().id();
            SessionTabControls.drawRow(graphics, minecraft.font, id, start, y, compact, SessionRosterHud.controls(minecraft));
            if (info.getLatency() < 0) return;
        }
        original.call(overlay, graphics, columnWidth, left, y, info);
    }

    @Inject(method = "getPlayerInfos", at = @At("RETURN"), cancellable = true)
    private void parallelworlds$appendSessionPlayers(CallbackInfoReturnable<List<PlayerInfo>> callback) {
        var remote = ConnectionManager.get().remotePlayers();
        if (!minecraft.hasSingleplayerServer() || remote.isEmpty()) {
            parallelworlds$entries.clear();
            return;
        }

        var listed = new ArrayList<>(callback.getReturnValue());
        var alreadyListed = new HashSet<UUID>();
        listed.forEach(info -> alreadyListed.add(info.getProfile().id()));
        parallelworlds$entries.keySet().retainAll(remote.stream().map(RemotePlayerSnapshot::playerId).toList());

        for (var player : remote.stream().sorted(Comparator.comparing(RemotePlayerSnapshot::displayName)).toList()) {
            if (listed.size() >= 80 || !alreadyListed.add(player.playerId())) continue;
            var info = parallelworlds$entries.get(player.playerId());
            if (info == null || !info.getProfile().name().equals(player.displayName())) {
                info = SessionTabEntries.entry(player.playerId(), player.displayName());
                parallelworlds$entries.put(player.playerId(), info);
            }
            SessionTabEntries.update(info);
            listed.add(info);
        }
        callback.setReturnValue(listed);
    }
}
