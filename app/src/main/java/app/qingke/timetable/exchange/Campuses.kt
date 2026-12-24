package app.qingke.timetable.exchange

/** University-published addresses. No account, credential or remote directory access. */
data class SchoolEntry(val name:String,val system:Campus,val url:String,val alias:String){
    val host=schoolUrl(url).host
}
val schools=listOf(
    SchoolEntry(Campus.ZF.school,Campus.ZF,Campus.ZF.address,"沈工 sygy"),
    SchoolEntry("广州理工学院",Campus.ZF,"https://jw.gzist.edu.cn/jwglxt","广理 gzlg"),
    SchoolEntry("湖州学院",Campus.ZF,"https://zfjw.zjhzu.edu.cn/jwglxt","湖院 hzxy"),
    SchoolEntry(Campus.QZ.school,Campus.QZ,Campus.QZ.address,"兰财 lzcj"),
    SchoolEntry("南昌大学",Campus.QZ,"https://jwpt.ncu.edu.cn/jsxsd/","昌大 ncdx"),
    SchoolEntry("湖南中医药大学",Campus.QZ,"https://jwxt.hnucm.edu.cn/","湖中医 hnzyy"),
    SchoolEntry("兰州交通大学",Campus.QZ,"https://jwgl.lzjtu.edu.cn/","兰交大 lzjt"),
    SchoolEntry(Campus.QG.school,Campus.QG,Campus.QG.address,"郑工 zzgc"),
    SchoolEntry("河南医药大学",Campus.QG,"https://qgjw.xxmu.edu.cn/cas/login.action","新乡医学院 新医 hnyy")
)
fun searchSchools(input:String,filter:Campus):List<SchoolEntry>{
    val words=input.trim().lowercase().split(Regex("\\s+")).filter{it.isNotBlank()}
    if(words.isEmpty())return schools.filter{it.system==filter}
    return schools.filter{s->
        val match="${s.name} ${s.system.title} ${s.alias} ${s.host}"
        words.all{it in match}
    }
}
