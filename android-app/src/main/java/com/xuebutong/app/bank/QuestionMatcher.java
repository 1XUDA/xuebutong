package com.xuebutong.app.bank;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 只接受题干和完整选项一致的唯一结果；不进行模糊猜测。 */
public final class QuestionMatcher {
    private static final Pattern OPTION=Pattern.compile("^[ \\t]*([A-DＡ-Ｄ])(?:[ \\t]*[.．、:：)）][ \\t]*(.*)|[ \\t]+(.+)|[ \\t]*)$");
    public static final class Entry {
        public final String type,stem,answer,explanation;public final String[] options;
        public Entry(String type,String stem,String[] options,String answer,String explanation){this.type=type;this.stem=stem;this.options=options;this.answer=answer;this.explanation=explanation;}
    }
    public static final class Match {
        public final String answer,explanation;
        Match(String answer,String explanation){this.answer=answer;this.explanation=explanation;}
    }
    public static String norm(String text){return Normalizer.normalize(text==null?"":text,Normalizer.Form.NFKC).replaceAll("[\\s\\u200b\\ufeff]+","").toLowerCase(Locale.ROOT);}
    private static String stem(String text){
        String s=Normalizer.normalize(text,Normalizer.Form.NFKC).trim();
        s=s.replaceFirst("^(?:\\[|\\()?(?:单选题|多选题|判断题|简答题)(?:\\]|\\))?[：:]?[ \\t]*\\n","");
        s=s.replaceFirst("^(?:(?:第[0-9一二三四五六七八九十]+题)|(?:[0-9]{1,4}[.、)）](?![0-9])))[ \\t]*","");
        s=s.replaceFirst("(?:\\n[ \\t]*(?:单选题|多选题|判断题|简答题|单选|多选|判断|简答)|[ \\t]+(?:单选题|多选题|判断题|简答题|单选|多选|判断|简答))$","");
        s=s.replaceFirst("(?<=[。！？.!?])(?:单选题|多选题|判断题|简答题|单选|多选|判断|简答)$","");
        return norm(s);
    }
    private static final class Parsed {String stem,type;LinkedHashMap<String,String> options=new LinkedHashMap<>();boolean valid=true;}
    private static Parsed parse(String question){
        Parsed p=new Parsed();StringBuilder head=new StringBuilder();String key=null;StringBuilder part=new StringBuilder();
        for(String line:question.split("\\r?\\n")){
            Matcher m=OPTION.matcher(line);
            if(m.matches()){
                if(key!=null){p.options.put(key,norm(part.toString()));part.setLength(0);}
                key=Normalizer.normalize(m.group(1),Normalizer.Form.NFKC);if(p.options.containsKey(key)){p.valid=false;return p;}
                String initial=m.group(2)!=null?m.group(2):m.group(3);if(initial!=null)part.append(initial);
            }else if(key==null){if(head.length()>0)head.append('\n');head.append(line);}
            else part.append(line);
        }
        if(key!=null)p.options.put(key,norm(part.toString()));String heading=Normalizer.normalize(head.toString(),Normalizer.Form.NFKC).trim();
        Matcher type=Pattern.compile("^(?:\\[|\\()?(单选题|多选题|判断题|简答题)(?:\\]|\\))?[：:]?[ \\t]*\\n|(?:\\s+|(?<=[。！？.!?]))(单选题|多选题|判断题|简答题|单选|多选|判断|简答)$").matcher(heading);
        if(type.find()){String t=type.group(1)!=null?type.group(1):type.group(2);p.type=t.endsWith("题")?t:t+"题";}
        p.stem=stem(heading);return p;
    }
    public static Match find(List<Entry> entries,String question){
        Parsed p=parse(question);if(!p.valid||p.stem.length()<2)return null;Entry found=null;
        for(Entry entry:entries){
            if(!p.stem.equals(stem(entry.stem))||(p.type!=null&&!p.type.equals(entry.type)))continue;
            boolean choice=entry.type.equals("单选题")||entry.type.equals("多选题");
            if(choice){Set<String> expected=new HashSet<>();int count=0;for(String option:entry.options)if(!norm(option).isEmpty()){count++;expected.add(norm(option));}if(expected.size()!=count||count<2||p.options.size()!=count||!new HashSet<>(p.options.values()).equals(expected))continue;}
            else if(!p.options.isEmpty())continue;
            if(found!=null)return null;found=entry;
        }
        if(found==null)return null;String answer=found.answer.trim();if(answer.isEmpty())return null;
        if(found.type.equals("单选题")||found.type.equals("多选题")){
            String letters=answer.toUpperCase(Locale.ROOT).replaceAll("[\\s、,，;；]","");if(!letters.matches("[A-D]+"))return null;
            StringBuilder mapped=new StringBuilder();Set<Character> seen=new HashSet<>();
            for(char ch:letters.toCharArray()){
                if(!seen.add(ch))return null;String target=norm(found.options[ch-'A']);if(target.isEmpty())return null;
                for(Map.Entry<String,String> option:p.options.entrySet())if(option.getValue().equals(target))mapped.append(option.getKey());
            }
            if(mapped.length()!=letters.length()||(found.type.equals("单选题")&&mapped.length()!=1))return null;answer=mapped.toString();
        }
        return new Match(answer,found.explanation);
    }
}
