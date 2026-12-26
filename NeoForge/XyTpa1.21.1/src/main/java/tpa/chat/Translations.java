package tpa.chat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 从 {@code assets/xy_tpa/lang/*.json} 加载模板；玩家语言 → en_us → 键名依次兜底。
 */
public final class Translations {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private static final Map<String, Map<String, String>> LANGUAGES = new ConcurrentHashMap<>();

   private Translations() {
   }

   public static void loadLanguages() {
      loadLanguage("en_us");
      loadLanguage("zh_cn");
   }

   private static void loadLanguage(String code) {
      String path = "/assets/xy_tpa/lang/" + code + ".json";

      try (InputStreamReader reader = new InputStreamReader(Objects.requireNonNull(Translations.class.getResourceAsStream(path)))) {
         Type type = (new TypeToken<Map<String, String>>() {}).getType();
         Map<String, String> messages = new Gson().fromJson(reader, type);
         if (messages != null) {
            LANGUAGES.put(code, messages);
            LOGGER.info("已加载语言: {}", code);
         }
      } catch (Exception e) {
         LOGGER.error("加载语言失败: {}", code, e);
      }
   }

   /** 取当前玩家语言的模板文本；取不到就退 en_us，再取不到就返回键名本身。 */
   public static String tr(ServerPlayer player, String key) {
      String language = "en_us";
      if (player != null) {
         try {
            language = player.clientInformation().language();
         } catch (Exception ignored) {
            // 客户端信息还没同步过来，用英文兜底即可，不影响游戏
         }
      }

      Map<String, String> map = LANGUAGES.get(language);
      if (map == null) {
         map = LANGUAGES.get("en_us");
      }

      String template = map == null ? null : map.get(key);
      return template == null ? key : template;
   }

    /** 取模板并填入占位符；模板缺失或格式错误时返回原文，避免玩家看到格式化异常。 */
    public static String tr(ServerPlayer player, String key, Object... args) {
       String template = tr(player, key);
       try {
          return String.format(Locale.ROOT, template, args);
       } catch (Exception e) {
          return template;
       }
    }
}
