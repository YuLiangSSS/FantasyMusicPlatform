package com.fantasy.library.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class SongIdsRequest {

    @NotEmpty(message = "请至少选择一首歌曲")
    private List<Long> songIds;
}
