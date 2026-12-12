package com.winlator.wowmobile;

import java.util.*;
import java.util.regex.*;

/** Complete owned UI messages only; preserves values inserted into placeholders. */
public final class ImitoTextCatalog {
    private static final Pattern ARG=Pattern.compile("%(?:(\\d+)\\$)?[-+ 0#]*\\d*(?:\\.\\d+)?[sdfiu]");
    private final Map<String,String> words;
    private final List<Template> templates=new ArrayList<>();
    private static final class Template {
        final Pattern pattern;
        final String translated;
        final List<Integer> arguments=new ArrayList<>();
        Template(String key,String value) {
            translated=value;
            Matcher matcher=ARG.matcher(key);StringBuilder regex=new StringBuilder("\\A");
            int end=0,index=1;
            while(matcher.find()) {
                regex.append(Pattern.quote(key.substring(end,matcher.start()))).append("(.*?)");
                arguments.add(matcher.group(1)==null?index++:Integer.parseInt(matcher.group(1)));
                end=matcher.end();
            }
            regex.append(Pattern.quote(key.substring(end))).append("\\z");
            pattern=Pattern.compile(regex.toString(),Pattern.DOTALL);
        }
        String render(String text) {
            Matcher found=pattern.matcher(text);if(!found.matches())return null;
            Map<Integer,String> values=new HashMap<>();
            for(int i=0;i<arguments.size();i++)values.put(arguments.get(i),found.group(i+1));
            Matcher fields=ARG.matcher(translated);StringBuffer result=new StringBuffer();int next=1;
            while(fields.find()) {
                int index=fields.group(1)==null?next++:Integer.parseInt(fields.group(1));
                String value=values.get(index);if(value==null)return null;
                fields.appendReplacement(result,Matcher.quoteReplacement(value));
            }
            fields.appendTail(result);return result.toString();
        }
    }
    public ImitoTextCatalog(Map<String,String> source) {
        words=Collections.unmodifiableMap(new HashMap<>(source));
        List<String> keys=new ArrayList<>(words.keySet());
        // A broad label such as "Update %s" must not consume a complete error message.
        keys.sort(Comparator.comparingInt((String key)->ARG.matcher(key).replaceAll("").length())
                .reversed().thenComparing(Comparator.naturalOrder()));
        for(String key:keys)if(ARG.matcher(key).find())templates.add(new Template(key,words.get(key)));
    }
    public String render(String text) {
        String exact=words.get(text);if(exact!=null)return exact;
        for(Template template:templates) {
            String result=template.render(text);if(result!=null)return result;
        }
        if(text.indexOf('\n')>=0) {
            String[] lines=text.split("\\n",-1);boolean changed=false;
            for(int i=0;i<lines.length;i++) {
                String result=render(lines[i]);if(!result.equals(lines[i]))changed=true;
                lines[i]=result;
            }
            if(changed)return String.join("\n",lines);
        }
        return text;
    }
}
