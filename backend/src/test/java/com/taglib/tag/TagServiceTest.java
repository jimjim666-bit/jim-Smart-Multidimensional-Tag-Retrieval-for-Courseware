package com.taglib.tag;

import com.taglib.common.exception.BizException;
import com.taglib.tag.entity.ResourceTag;
import com.taglib.tag.mapper.ResourceTagMapper;
import com.taglib.tag.mapper.TagMapper;
import com.taglib.tag.service.TagInput;
import com.taglib.tag.service.TagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static com.taglib.tag.service.TagService.Mode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TagServiceTest {
    final TagMapper tags = mock(TagMapper.class);
    final ResourceTagMapper bindings = mock(ResourceTagMapper.class);
    final TagService service = new TagService(tags, bindings);

    @BeforeEach void owner() {
        when(bindings.lockOwned(10, 1)).thenReturn(10L);
    }

    @ParameterizedTest @ValueSource(ints = {1, 50})
    void acceptsLengthBoundaries(int length) {
        String name = "📚".repeat(length);
        assertEquals(name, createInput(name).tagName());
    }

    @ParameterizedTest @ValueSource(ints = {0, 51})
    void rejectsInvalidLength(int length) {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> createInput("📚".repeat(length))).getCode());
    }

    private TagInput.Create createInput(String name) {
        return new TagInput.Create(name, TagInput.Dimension.COURSE, TagInput.Scope.PUBLIC);
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "1.5", "9223372036854775808", "x"})
    void invalidId(String value) {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class, () -> TagInput.id(value)).getCode());
    }

    @Test void appendOnlyWritesNewRelations() {
        Set<Long> selected = new TagInput.Selection(List.of("2","3","3")).ids(false);
        when(tags.lockSelectable(1, selected)).thenReturn(List.of(2L,3L));
        when(bindings.current(10)).thenReturn(Set.of(2L));
        service.save(1,10,selected,APPEND);
        verify(bindings).insertAll(List.of(new ResourceTag(10,3)));
        verify(bindings,never()).remove(anyLong(),anyLong());
    }

    @Test void invalidSelectionAbortsBeforeChanges() {
        Set<Long> ids = Set.of(2L,3L);
        when(tags.lockSelectable(1,ids)).thenReturn(List.of(2L));
        for (TagService.Mode mode : TagService.Mode.values()) {
            assertEquals("TAG_INVALID", assertThrows(BizException.class,
                    () -> service.save(1,10,ids,mode)).getCode());
        }
        verify(bindings,never()).insertAll(anyList());
        verify(bindings,never()).remove(anyLong(),anyLong());
    }

    @Test void replacementLimitUsesFinalDistinctCount() {
        Set<Long> ids = LongStream.rangeClosed(1,21).boxed().collect(Collectors.toSet());
        when(tags.lockSelectable(1,ids)).thenReturn(List.copyOf(ids));
        assertEquals("TAG_INVALID", assertThrows(BizException.class,
                () -> service.save(1,10,ids,REPLACE)).getCode());
        verify(bindings,never()).insertAll(anyList());
    }
}
