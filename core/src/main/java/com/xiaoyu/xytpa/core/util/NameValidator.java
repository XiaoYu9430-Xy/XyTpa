package com.xiaoyu.xytpa.core.util;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * 家名 / 地标名的统一处理：查表用的规范化，以及列表展示用的排序。
 */
public final class NameValidator {
   /** 名称最大长度（按字符计，16 个汉字完全够用）。 */
   private static final int MAX_LENGTH = 16;

   /** 不允许出现在名字里的字符：颜色码、格式化符号、路径符号等。 */
   private static final String ILLEGAL_CHARS = "§&%$#@!*(){}[]|\\;:'\"<>?/`~";

   private static final ThreadLocal<Collator> COLLATOR = ThreadLocal.withInitial(NameValidator::createCollator);

   private NameValidator() {
   }

   private static Collator createCollator() {
      Collator collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
      collator.setStrength(Collator.PRIMARY);
      return collator;
   }

   /** 查表用的键：去掉首尾空白并转小写。 */
   public static String normalize(String name) {
      return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
   }

   /** 校验名称：非空、去空白后不超过 {@link #MAX_LENGTH} 个字符、不含非法字符。 */
   public static boolean isValid(String name) {
      if (name == null) {
         return false;
      }

      String trimmed = name.trim();
      if (trimmed.isEmpty() || trimmed.length() > MAX_LENGTH) {
         return false;
      }

      for (int i = 0; i < trimmed.length(); i++) {
         if (ILLEGAL_CHARS.indexOf(trimmed.charAt(i)) >= 0) {
            return false;
         }
      }

      return true;
   }

   /** 展示用名称：保留玩家输入的大小写，只去首尾空白。 */
   public static String display(String name) {
      return name == null ? "" : name.trim();
   }

   /** 把一组名字按中文拼音顺序排好（英文大小写不敏感）。 */
   public static List<String> sorted(Collection<String> names) {
      List<String> list = new ArrayList<>(names);
      list.sort(COLLATOR.get());
      return list;
   }
}
