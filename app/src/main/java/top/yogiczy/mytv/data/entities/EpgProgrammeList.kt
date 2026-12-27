package top.yogiczy.mytv.data.entities

import kotlinx.serialization.Serializable

@Serializable
data class EpgProgrammeList(
    val value: List<EpgProgramme> = emptyList(),
) : List<EpgProgramme> by value
