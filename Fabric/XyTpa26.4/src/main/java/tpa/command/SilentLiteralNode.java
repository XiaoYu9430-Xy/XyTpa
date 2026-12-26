package tpa.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;

import java.util.concurrent.CompletableFuture;

/**
 * 字面量节点：完整保留子节点供命令树同步，只关闭该字面量自身的 Tab 补全。
 */
final class SilentLiteralNode extends LiteralCommandNode<CommandSourceStack> {
   SilentLiteralNode(LiteralCommandNode<CommandSourceStack> source) {
      super(source.getLiteral(), source.getCommand(), source.getRequirement(), source.getRedirect(),
         source.getRedirectModifier(), source.isFork());
      for (CommandNode<CommandSourceStack> child : source.getChildren()) {
         addChild(child);
      }
   }

   @Override
   public CompletableFuture<Suggestions> listSuggestions(CommandContext<CommandSourceStack> context,
                                                         SuggestionsBuilder builder) {
      return Suggestions.empty();
   }
}
