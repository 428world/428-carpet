package smp.carpet428.motd;

import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Compatibility markup for MOTD tasks: \red, \bold, \reset, etc. */
public final class MotdMarkup {
    private static final Map<String, ChatFormatting> COLORS=Map.ofEntries(
        Map.entry("black",ChatFormatting.BLACK),Map.entry("dark_blue",ChatFormatting.DARK_BLUE),Map.entry("dark_green",ChatFormatting.DARK_GREEN),Map.entry("dark_aqua",ChatFormatting.DARK_AQUA),Map.entry("dark_red",ChatFormatting.DARK_RED),Map.entry("dark_purple",ChatFormatting.DARK_PURPLE),Map.entry("gold",ChatFormatting.GOLD),Map.entry("gray",ChatFormatting.GRAY),Map.entry("dark_gray",ChatFormatting.DARK_GRAY),Map.entry("blue",ChatFormatting.BLUE),Map.entry("green",ChatFormatting.GREEN),Map.entry("aqua",ChatFormatting.AQUA),Map.entry("red",ChatFormatting.RED),Map.entry("light_purple",ChatFormatting.LIGHT_PURPLE),Map.entry("yellow",ChatFormatting.YELLOW),Map.entry("white",ChatFormatting.WHITE));
    private MotdMarkup(){}
    public static Component parse(String input){MutableComponent result=Component.empty();Style style=Style.EMPTY;StringBuilder plain=new StringBuilder();for(int i=0;i<input.length();){String token=input.charAt(i)=='\\'?tokenAt(input,i+1):null;if(token!=null){if(!plain.isEmpty()){result.append(Component.literal(plain.toString()).setStyle(style));plain.setLength(0);}if(COLORS.containsKey(token))style=style.withColor(COLORS.get(token));else if(token.equals("bold"))style=style.withBold(true);else if(token.equals("obfuscated"))style=style.withObfuscated(true);else if(token.equals("strikethrough"))style=style.withStrikethrough(true);else if(token.equals("underline"))style=style.withUnderlined(true);else if(token.equals("italic"))style=style.withItalic(true);else style=Style.EMPTY;i+=token.length()+1;continue;}plain.append(input.charAt(i++));}if(!plain.isEmpty())result.append(Component.literal(plain.toString()).setStyle(style));return result;}
    private static String tokenAt(String input,int start){String match=null;for(String token:COLORS.keySet())if(input.startsWith(token,start)&&(match==null||token.length()>match.length()))match=token;for(String token:new String[]{"strikethrough","obfuscated","underline","italic","bold","reset"})if(input.startsWith(token,start)&&(match==null||token.length()>match.length()))match=token;return match;}
}
