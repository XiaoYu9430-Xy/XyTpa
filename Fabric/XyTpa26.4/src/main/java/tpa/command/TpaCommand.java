package tpa.command;

import com.xiaoyu.xytpa.core.command.CommandArgs;
import net.minecraft.server.permissions.Permission.HasCommandLevel;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.RequestCreationResult;
import com.xiaoyu.xytpa.core.api.RequestPreferenceService;
import com.xiaoyu.xytpa.core.api.RequestService;
import com.xiaoyu.xytpa.core.api.TeleportFailure;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.api.TeleportOptions;
import com.xiaoyu.xytpa.core.api.TeleportService;
import tpa.chat.ChatComponents;
import tpa.chat.Messages;
import tpa.chat.RequestMessageBuilder;
import tpa.chat.Translations;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.TpaConfig;
import com.xiaoyu.xytpa.core.data.model.TpaRequest;
import com.xiaoyu.xytpa.core.teleport.TeleportPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * 传送请求相关子命令，统一挂在 {@code /xytpa} 根命令下：
 * {@code /xytpa tpa <玩家>}、{@code /xytpa tpahere <玩家>}、{@code /xytpa tpaccept [ID]}、
 * {@code /xytpa tpreject [ID]}，以及 {@code /xytpa ignore|unignore|ignorelist}。
 */
public class TpaCommand {
   private final RequestService requestService;
   private final RequestPreferenceService preferenceService;
   private final Supplier<TeleportService> teleportService;
   private final ConfigLoader configLoader;

   public TpaCommand(RequestService requestService, RequestPreferenceService preferenceService,
                     Supplier<TeleportService> teleportService, ConfigLoader configLoader) {
      this.requestService = requestService;
      this.preferenceService = preferenceService;
      this.teleportService = teleportService;
      this.configLoader = configLoader;
   }

   /** {@code /xytpa help} */
   public LiteralArgumentBuilder<CommandSourceStack> helpSubcommand() {
      return Commands.literal("help").executes(context -> showHelp(context.getSource()));
   }

   /** {@code /xytpa tpa <玩家>}；不带参数显示帮助。 */
   public LiteralArgumentBuilder<CommandSourceStack> tpaSubcommand() {
      return Commands.literal("tpa")
         .executes(context -> showHelp(context.getSource()))
         .then(Commands.argument(CommandArgs.PLAYER, StringArgument.word())
            .suggests(SuggestionProviders.serverOnly(this::suggestPlayers))
            .executes(context -> executeTpa(context, false)));
   }

   /** {@code /xytpa tpahere <玩家>} */
   public LiteralArgumentBuilder<CommandSourceStack> tpahereSubcommand() {
      return Commands.literal("tpahere")
         .then(Commands.argument(CommandArgs.PLAYER, StringArgument.word())
            .suggests(SuggestionProviders.serverOnly(this::suggestPlayers))
            .executes(context -> executeTpa(context, true)));
   }

   /** {@code /xytpa tpaccept [ID]}：ID 可选，不填就接受最近收到的一条。 */
   public LiteralArgumentBuilder<CommandSourceStack> tpAcceptSubcommand() {
      return Commands.literal("tpaccept")
         .executes(context -> acceptLatest(context.getSource()))
         .then(Commands.argument(CommandArgs.REQUEST_ID, StringArgument.string())
            .executes(context -> executeAccept(context.getSource(), StringArgument.getString(context, CommandArgs.REQUEST_ID))));
   }

   /** {@code /xytpa tpreject [ID]}：ID 可选，不填就拒绝最近收到的一条。 */
   public LiteralArgumentBuilder<CommandSourceStack> tpRejectSubcommand() {
      return Commands.literal("tpreject")
         .executes(context -> rejectLatest(context.getSource()))
         .then(Commands.argument(CommandArgs.REQUEST_ID, StringArgument.string())
            .executes(context -> executeReject(context.getSource(), StringArgument.getString(context, CommandArgs.REQUEST_ID))));
   }

   /** {@code /xytpa ignore <玩家>} */
   public LiteralArgumentBuilder<CommandSourceStack> ignoreSubcommand() {
      return Commands.literal("ignore")
         .then(Commands.argument(CommandArgs.PLAYER, StringArgument.word())
            .suggests(SuggestionProviders.serverOnly(this::suggestPlayers))
            .executes(this::executeIgnore));
   }

   /** {@code /xytpa unignore <玩家>} */
   public LiteralArgumentBuilder<CommandSourceStack> unignoreSubcommand() {
      return Commands.literal("unignore")
         .then(Commands.argument(CommandArgs.PLAYER, StringArgument.word())
            .suggests(SuggestionProviders.serverOnly(this::suggestIgnored))
            .executes(this::executeUnignore));
   }

   /** {@code /xytpa ignorelist} */
   public LiteralArgumentBuilder<CommandSourceStack> ignoreListSubcommand() {
      return Commands.literal("ignorelist").executes(context -> executeIgnoreList(context.getSource()));
   }

   private CompletableFuture<Suggestions> suggestPlayers(MinecraftServer server,
                                                          CommandContext<? extends SuggestionContext> context,
                                                          SuggestionsBuilder builder) {
      CommandSourceStack source = (CommandSourceStack) context.getSource();
      ServerPlayer self = source.getPlayer();
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player != self) {
            builder.suggest(player.getName().getString());
         }
      }

      return builder.buildFuture();
   }

   private CompletableFuture<Suggestions> suggestIgnored(MinecraftServer server,
                                                         CommandContext<? extends SuggestionContext> context,
                                                         SuggestionsBuilder builder) {
      ServerPlayer player = ((CommandSourceStack) context.getSource()).getPlayer();
      if (player != null) {
         for (String name : this.preferenceService.getIgnoredPlayers(player.getUUID()).values()) {
            if (name != null && name.regionMatches(true, 0, builder.getRemaining(), 0, builder.getRemaining().length())) {
               builder.suggest(name);
            }
         }
      }

      return builder.buildFuture();
   }

   private int executeTpa(CommandContext<CommandSourceStack> context, boolean isTpaHere) {
      ServerPlayer requester = CommandSupport.playerOrNull(context.getSource());
      if (requester == null) {
         return 0;
      }

      PlayerView requesterView = new ServerPlayerAdapter(requester);
      TpaConfig config = this.configLoader.current();
      if (!config.tpaEnabled) {
         requesterView.sendMessage("tpamod.tpa.disabled");
         return 0;
      }
      String targetName = StringArgument.getString(context, CommandArgs.PLAYER);
      ServerPlayer target = context.getSource().getServer().getPlayerList().getPlayerByName(targetName);
      if (target == null) {
         requesterView.sendMessage("tpamod.tpa.player_offline");
         return 0;
      }
      if (target == requester) {
         requesterView.sendMessage("tpamod.tpa.self_request");
         return 0;
      }
      if (this.preferenceService.isIgnored(target.getUUID(), requester.getUUID())) {
         requesterView.sendMessage("tpamod.tpa.ignored");
         return 0;
      }

      String requestId = UUID.randomUUID().toString();
      RequestCreationResult result = this.requestService.createRequest(requester.getUUID(), target.getUUID(), isTpaHere, requestId);
      switch (result) {
         case SUCCESS -> {
         }
         case REQUESTER_LIMIT -> {
            requesterView.sendMessage("tpamod.tpa.too_many", config.maxPendingRequestsPerRequester);
            return 0;
         }
         case TARGET_LIMIT -> {
            requesterView.sendMessage("tpamod.tpa.target_busy", config.maxPendingRequestsPerTarget);
            return 0;
          }
          case COOLDOWN -> {
             int remainingSeconds = Math.max(1,
                this.requestService.getRemainingRequestCooldownSeconds(requester.getUUID()));
             requesterView.sendMessage("tpamod.tpa.cooldown", remainingSeconds);
             return 0;
          }
      }

      Messages.sendRequest(target, RequestMessageBuilder.create(requester, target, isTpaHere, requestId, config.requestTimeoutSeconds));
      String targetNameText = Objects.requireNonNull(target.getDisplayName()).getString();
      requesterView.sendMessage(isTpaHere ? "tpamod.tpa.request_sent_tpahere" : "tpamod.tpa.request_sent_tpa", targetNameText);
      return 1;
   }

   private int executeIgnore(CommandContext<CommandSourceStack> context) {
      ServerPlayer player = CommandSupport.playerOrNull(context.getSource());
      if (player == null) {
         return 0;
      }

      String name = StringArgument.getString(context, CommandArgs.PLAYER);
      ServerPlayer target = context.getSource().getServer().getPlayerList().getPlayerByName(name);
      if (target == null) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.player_offline");
         return 0;
      }
      if (target == player) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.ignore_self");
         return 0;
      }
      if (this.preferenceService.isIgnored(player.getUUID(), target.getUUID())) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.already_ignored", target.getName().getString());
         return 0;
      }

      this.preferenceService.ignore(player.getUUID(), target.getUUID(), target.getName().getString());
      this.savePreferences(player, context.getSource().getServer(), "tpamod.tpa.ignored_player", target.getName().getString());
      return 1;
   }

   private int executeUnignore(CommandContext<CommandSourceStack> context) {
      ServerPlayer player = CommandSupport.playerOrNull(context.getSource());
      if (player == null) {
         return 0;
      }

      String name = StringArgument.getString(context, CommandArgs.PLAYER);
      ServerPlayer online = context.getSource().getServer().getPlayerList().getPlayerByName(name);
      UUID ignoredId;
      String ignoredName;
      if (online != null) {
         ignoredId = online.getUUID();
         ignoredName = online.getName().getString();
      } else {
         ignoredId = this.preferenceService.findIgnoredByName(player.getUUID(), name);
         ignoredName = name;
      }
      if (ignoredId == null || !this.preferenceService.isIgnored(player.getUUID(), ignoredId)) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.not_ignored", name);
         return 0;
      }

      this.preferenceService.unignore(player.getUUID(), ignoredId);
      this.savePreferences(player, context.getSource().getServer(), "tpamod.tpa.unignored_player", ignoredName);
      return 1;
   }

   /** 偏好写入成功后，在下一次服务器主线程任务中发送确认；写入失败只提示保存失败。 */
   private void savePreferences(ServerPlayer player, MinecraftServer server, String successKey, Object... args) {
      PlayerView view = new ServerPlayerAdapter(player);
      this.preferenceService.saveAsync(
         () -> server.execute(() -> view.sendMessage(successKey, args)),
         () -> server.execute(() -> view.sendMessage("tpamod.error.save_failed")));
   }

   private int executeIgnoreList(CommandSourceStack source) {
      ServerPlayer player = CommandSupport.playerOrNull(source);
      if (player == null) {
         return 0;
      }

      Map<UUID, String> ignored = this.preferenceService.getIgnoredPlayers(player.getUUID());
      if (ignored.isEmpty()) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.ignorelist_empty");
         return 0;
      }

      List<String> names = new ArrayList<>();
      for (Map.Entry<UUID, String> entry : ignored.entrySet()) {
         names.add(entry.getValue() == null ? entry.getKey().toString() : entry.getValue());
      }
      new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.ignorelist", String.join(", ", names));
      return 1;
   }

   private int acceptLatest(CommandSourceStack source) {
      ServerPlayer player = CommandSupport.playerOrNull(source);
      if (player == null) {
         return 0;
      }

      TpaRequest request = this.requestService.getLatestRequestForTarget(player.getUUID());
      if (request == null) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.no_pending");
         return 0;
      }

      return executeAccept(source, request.requestId);
   }

   private int rejectLatest(CommandSourceStack source) {
      ServerPlayer player = CommandSupport.playerOrNull(source);
      if (player == null) {
         return 0;
      }

      TpaRequest request = this.requestService.getLatestRequestForTarget(player.getUUID());
      if (request == null) {
         new ServerPlayerAdapter(player).sendMessage("tpamod.tpa.no_pending");
         return 0;
      }

      return executeReject(source, request.requestId);
   }

   private int executeAccept(CommandSourceStack source, String requestId) {
      ServerPlayer player = CommandSupport.playerOrNull(source);
      if (player == null) {
         return 0;
      }

      PlayerView playerView = new ServerPlayerAdapter(player);
      TpaRequest request = this.requestService.getRequest(requestId);
      if (request == null) {
         playerView.sendMessage("tpamod.tpa.request_expired");
         return 0;
      }
      if (!request.target.equals(player.getUUID())) {
         playerView.sendMessage("tpamod.tpa.not_your_request");
         return 0;
      }

      ServerPlayer requester = source.getServer().getPlayerList().getPlayer(request.requester);
      if (requester == null) {
         playerView.sendMessage("tpamod.tpa.requester_offline");
         return 0;
      }

      TeleportService service = this.teleportService.get();
      if (service == null) {
         playerView.sendMessage("tpamod.error.internal");
         return 0;
      }
      TpaRequest accepted = this.requestService.claimRequest(requestId);
      if (accepted == null) {
         playerView.sendMessage("tpamod.tpa.request_expired");
         return 0;
      }

      // /xytpa tpa：请求者移动到目标身边；/xytpa tpahere：目标把请求者拉过来（即被请求传送的那位动）
      ServerPlayer mover = accepted.isTpaHere ? player : requester;
      ServerPlayer anchor = accepted.isTpaHere ? requester : player;
      UUID moverId = mover.getUUID();
      UUID anchorId = anchor.getUUID();
      MinecraftServer server = source.getServer();
      TeleportMode mode = accepted.isTpaHere ? TeleportMode.TPA_HERE : TeleportMode.TPA;
      TeleportOptions options = new TeleportOptions(accepted.requester, anchorId);
      service.teleport(
         new ServerPlayerAdapter(mover),
         anchor.level().dimension().identifier().toString(),
         anchor.getX(), anchor.getY(), anchor.getZ(),
         anchor.getYRot(), anchor.getXRot(),
         mode,
         options,
         (result, currentPlayer) -> {
            ServerPlayer currentRequest = server.getPlayerList().getPlayer(request.requester);
            ServerPlayer currentMover = server.getPlayerList().getPlayer(moverId);
            ServerPlayer currentAnchor = server.getPlayerList().getPlayer(anchorId);

            if (result.success()) {
               String anchorName = currentAnchor != null ? currentAnchor.getName().getString() : anchor.getName().getString();
               String moverName = currentMover != null ? currentMover.getName().getString() : mover.getName().getString();
               if (currentMover != null) {
                  new ServerPlayerAdapter(currentMover).sendMessage("tpamod.tpa.teleported_to", anchorName);
               }
               if (currentAnchor != null) {
                  new ServerPlayerAdapter(currentAnchor).sendMessage("tpamod.tpa.player_teleported_to_you", moverName);
               }
            } else {
                String failureKey = TeleportPolicy.failureMessageKey(result.failure());
                if (result.failure() == TeleportFailure.TELEPORT_COOLDOWN) {
                   // 冷却记在发起请求的玩家身上；/xytpa tpahere 时他是锚点而不是被传送的一方。
                   int remainingSeconds = Math.max(1, result.remainingSeconds());
                   if (currentRequest != null) {
                     new ServerPlayerAdapter(currentRequest).sendMessage(failureKey, remainingSeconds);
                   }
                   ServerPlayer other = accepted.requester.equals(moverId) ? currentAnchor : currentMover;
                   if (other != null) {
                     new ServerPlayerAdapter(other).sendMessage(failureKey, remainingSeconds);
                   }
               } else {
                  if (currentMover != null) {
                     new ServerPlayerAdapter(currentMover).sendMessage(failureKey);
                  }
                  if (currentAnchor != null) {
                     new ServerPlayerAdapter(currentAnchor).sendMessage("tpamod.tpa.teleport_fail");
                  }
               }
            }
         });
      return 1;
   }

   private int executeReject(CommandSourceStack source, String requestId) {
      ServerPlayer player = CommandSupport.playerOrNull(source);
      if (player == null) {
         return 0;
      }

      PlayerView playerView = new ServerPlayerAdapter(player);
      TpaRequest request = this.requestService.getRequest(requestId);
      if (request == null) {
         playerView.sendMessage("tpamod.tpa.request_expired");
         return 0;
      }
      if (!request.target.equals(player.getUUID())) {
         playerView.sendMessage("tpamod.tpa.not_your_request");
         return 0;
      }

      ServerPlayer requester = source.getServer().getPlayerList().getPlayer(request.requester);
      if (requester != null) {
         new ServerPlayerAdapter(requester).sendMessage("tpamod.tpa.player_rejected_request", player.getName().getString());
      }

      playerView.sendMessage("tpamod.tpa.request_rejected");
      this.requestService.removeRequest(requestId);
      return 1;
   }

   /** 帮助页：按功能分组、每项一行编号，命令可点击填入输入框；OP4 额外显示管理员命令与配置项。 */
   public int showHelp(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         for (String key : List.of("tpamod.help.console_title", "tpamod.help.console_player",
            "tpamod.help.console_admin")) {
            Messages.sendConsole(source, key);
         }
         return 1;
      }

      boolean op = player.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS));

      Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_tpa"));
      sendHelpEntries(player, 1,
         new String[]{Translations.tr(player, "tpamod.help.usage.tpa"), "/xytpa tpa ", "tpamod.help.hover.tpa"},
         new String[]{Translations.tr(player, "tpamod.help.usage.tpahere"), "/xytpa tpahere ", "tpamod.help.hover.tpahere"},
         new String[]{Translations.tr(player, "tpamod.help.usage.tpaccept"), "/xytpa tpaccept ", "tpamod.help.hover.tpaccept"},
         new String[]{Translations.tr(player, "tpamod.help.usage.tpreject"), "/xytpa tpreject ", "tpamod.help.hover.tpreject"},
         new String[]{Translations.tr(player, "tpamod.help.usage.ignore"), "/xytpa ignore ", "tpamod.help.hover.tpa_ignore"},
         new String[]{Translations.tr(player, "tpamod.help.usage.unignore"), "/xytpa unignore ", "tpamod.help.hover.tpa_unignore"},
         new String[]{Translations.tr(player, "tpamod.help.usage.ignorelist"), "/xytpa ignorelist", "tpamod.help.hover.tpa_ignorelist"});

      Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_home"));
      sendHelpEntries(player, 1,
         new String[]{Translations.tr(player, "tpamod.help.usage.home"), "/xytpa home ", "tpamod.help.hover.home"},
         new String[]{Translations.tr(player, "tpamod.help.usage.set_home"), "/xytpa set home ", "tpamod.help.hover.set_home"},
         new String[]{Translations.tr(player, "tpamod.help.usage.del_home"), "/xytpa del home ", "tpamod.help.hover.del_home"},
         new String[]{Translations.tr(player, "tpamod.help.usage.list_homes"), "/xytpa list homes", "tpamod.help.hover.list_homes"});

      Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_landmark"));
      int landmarkIndex = sendHelpEntries(player, 1,
         new String[]{Translations.tr(player, "tpamod.help.usage.landmark"), "/xytpa landmark ", "tpamod.help.hover.landmark"},
         new String[]{Translations.tr(player, "tpamod.help.usage.list_landmarks"), "/xytpa list landmarks", "tpamod.help.hover.list_landmarks"});
      if (op) {
         sendHelpEntries(player, landmarkIndex,
            new String[]{Translations.tr(player, "tpamod.help.usage.set_landmark"), "/xytpa set landmark ", "tpamod.help.hover.set_landmark"},
            new String[]{Translations.tr(player, "tpamod.help.usage.del_landmark"), "/xytpa del landmark ", "tpamod.help.hover.del_landmark"});
      }

      Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_back"));
      sendHelpEntries(player, 1,
         new String[]{Translations.tr(player, "tpamod.help.usage.back"), "/xytpa back", "tpamod.help.hover.back"},
         new String[]{Translations.tr(player, "tpamod.help.usage.backdeath"), "/xytpa backdeath", "tpamod.help.hover.backdeath"},
         new String[]{Translations.tr(player, "tpamod.help.usage.clearback"), "/xytpa clearback", "tpamod.help.hover.clearback"});

      if (op) {
         Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_admin"));
         sendHelpEntries(player, 1,
            new String[]{Translations.tr(player, "tpamod.help.usage.reload"), "/xytpa set reload", "tpamod.help.hover.reload"},
            new String[]{Translations.tr(player, "tpamod.help.usage.save"), "/xytpa set save", "tpamod.help.hover.save"});
      }

      Messages.send(player, ChatComponents.gray(Translations.tr(player, "tpamod.help.hint")));
      return 1;
   }

   private int sendHelpEntries(ServerPlayer player, int startIndex, String[]... entries) {
      int index = startIndex;
      for (String[] entry : entries) {
         Messages.send(player, ChatComponents.helpEntry(player, index++, entry[0], entry[1], entry[2]));
      }
      return index;
   }
}
