package com.sysadminanywhere.domain;

import com.sysadminanywhere.common.directory.model.AD;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ObjectToListMapConverter {

    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static List<Map<String, Object>> convertToListMap(List<?> objectList, String[] attributes) {
        return convert(objectList, attributes, true);
    }

    public static List<Map<String, Object>> convertToRawListMap(List<?> objectList, String[] attributes) {
        return convert(objectList, attributes, false);
    }

    private static List<Map<String, Object>> convert(List<?> objectList, String[] attributes, boolean formatDates) {
        List<Map<String, Object>> result = new ArrayList<>();

        if (objectList == null || objectList.isEmpty()) {
            return result;
        }

        Set<String> selected = new HashSet<>(Arrays.asList(attributes));
        for (Object obj : objectList) {
            if (obj != null) {
                Map<String, Object> fieldMap = convertObjectToMap(obj, selected, formatDates);
                result.add(fieldMap);
            }
        }

        return result;
    }

    private static Map<String, Object> convertObjectToMap(Object obj, Set<String> attributes, boolean formatDates) {
        Map<String, Object> fieldMap = new HashMap<>();

        try {
            Class<?> clazz = obj.getClass();
            Field[] fields = clazz.getDeclaredFields();

            for (Field field : fields) {
                AD property = field.getAnnotation(AD.class);
                if (property == null || !attributes.contains(property.name())) continue;
                field.setAccessible(true);
                Object value = field.get(obj);
                if (formatDates && value instanceof LocalDateTime time) value = time.format(DATE_TIME_FORMAT);
                fieldMap.put(property.name(), value);
            }
        } catch (IllegalAccessException e) {
            throw new RuntimeException("Error", e);
        }

        return fieldMap;
    }

}