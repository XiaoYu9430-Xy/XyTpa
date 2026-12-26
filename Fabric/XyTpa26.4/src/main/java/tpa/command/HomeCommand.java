package tpa.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import tpa.api.HomeService;
import tpa.api.PlayerView;
import tpa.chat.ChatButtons;
import tpa.chat.ChatClickCommands;
import tpa.chat.ChatComponents;
import tpa.chat.Messages;

import java.util.List;

/**
 * 家相关子命令，挂在 {@code /xytpa} 根命令下：{@code /xytpa home [名称]} 用于传送；
 * 新增、删除、列表由 {@code /xytpa set home}、{@code /xytpa del home}、{@code /xytpa list homes} 提供。
 */
public class HomeCommand {
   private final HomeService homeService;

   public final SuggestionProvider<CommandSourceStack> homeSuggestions;
   public final SuggestionProvider<CommandSourceStack> homeSuggestionsWithDefault;

   public HomeCommand(HomeService homeService) {
      this.homeService = homeService;
      this.homeSuggestions = (context, builder) -> {
         ServerPlayer player = context.getSource().getPlayer();
         if (player != null) {
            PlayerView wrapped = new ServerPlayerAdapter(player);
            for (String home : this.homeService.getHomeNamesForTabComplete(wrapped, builder.getRemaining())) {
               builder.suggest(home);
            }
         }

         return builder.buildFuture();
      };
      this.homeSuggestionsWithDefault = (context, builder) -> {
         ServerPlayer player = context.getSource().getPlayer();
         if (player != null) {
            PlayerView wrapped = new ServerPlayerAdapter(player);
            String input = builder.getRemaining();
            List<String> homes = this.homeService.getHomeNamesForTabComplete(wrapped, input);
            boolean hasHomeDefault = homes.stream().anyMatch("home"::equalsIgnoreCase);
            if (hasHomeDefault && (input.isEmpty() || "home".startsWith(input.toLowerCase()))) {
               builder.suggest("home");
            }

            for (String home : homes) {
               if (!"home".equalsIgnoreCase(home)) {
                  builder.suggest(home);
               }
            }
         }

         return builder.buildFuture();
      };
   }

   /** {@code /xytpa home [名称]} */
   public LiteralArgumentBuilder<CommandSourceStack> homeSubcommand() {
      return Commands.literal("home")
         .executes(context -> executeHome(context.getSource(), "home"))
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.homeSuggestionsWithDefault)
               .executes(context -> executeHome(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa set home [名称]} */
   public LiteralArgumentBuilder<CommandSourceStack> setSubcommand() {
      return Commands.literal("home")
         .executes(context -> executeSetHome(context.getSource(), "home"))
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.homeSuggestions)
               .executes(context -> executeSetHome(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa del home <名称>} */
   public LiteralArgumentBuilder<CommandSourceStack> deleteSubcommand() {
      return Commands.literal("home")
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.homeSuggestions)
               .executes(context -> executeDelHome(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa list homes} */
   public LiteralArgumentBuilder<CommandSourceStack> listSubcommand() {
      return Commands.literal("homes").executes(context -> executeListHomes(context.getSource()));
   }

   private int executeHome(CommandSourceStack source, String homeName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.homeService.teleportHome(wrapped, homeName) ? 1 : 0;
   }

   private int executeSetHome(CommandSourceStack source, String homeName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.homeService.setHome(wrapped, homeName) ? 1 : 0;
   }

   private int executeDelHome(CommandSourceStack source, String homeName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.homeService.deleteHome(wrapped, homeName) ? 1 : 0;
   }

   /** 标题 + 可点击的家名列表 + 提示。 */
   private int executeListHomes(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      List<String> homes = this.homeService.getHomeNames(wrapped);
      if (homes.isEmpty()) {
         wrapped.sendMessage("tpamod.homes.empty");
         return 0;
      }

      int maxHomes = this.homeService.getMaxHomesPerPlayer();
      MutableComponent title = Component.literal("")
         .append(ChatComponents.text(Messages.tr(player, "tpamod.homes.title"), ChatFormatting.GOLD))
         .append(Component.literal(" " + homes.size() + "/" + maxHomes).withStyle(ChatFormatting.GRAY));
      Messages.send(player, title);

      MutableComponent line = Component.literal("");
      for (int i = 0; i < homes.size(); i++) {
         String home = homes.get(i);
         if (i > 0) {
            line.append(Component.literal(" "));
         }

         line.append(ChatButtons.runChip(player, home, ChatClickCommands.home(home), "tpamod.homes.chip_hover", home));
      }

      Messages.send(player, line);
      wrapped.sendMessage("tpamod.homes.hint");
      return 1;
   }
}
