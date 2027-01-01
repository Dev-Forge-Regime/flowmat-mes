package org.myweb.flowmat.mes.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.item.ItemSource.SourceItem;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;

class ItemIntegrationTest extends IntegrationTestSupport {

    private Map<String, Object> body(String code, String name, Object version) {
        Map<String, Object> body = new HashMap<>(Map.of("projectId", project, "itemCode", code, "itemName", name, "unitCode", "EA"));
        body.put("expectedVersion", version);
        return body;
    }

    @Test
    void aLocalItemIsAddedAndChangedByItsVersion() {
        String id = item("A-1");
        assertThat(put("lee", "/api/items/" + id, body("A-1", "손잡이", 0)).data().path("version").asInt()).isEqualTo(1);
        assertThat(put("lee", "/api/items/" + id, body("A-1", "다른 이름", 0)).status()).isEqualTo(409);
        assertThat(put("lee", "/api/items/" + id, body("A-2", "손잡이", 1)).status()).isEqualTo(200);
        item("A-1");
        assertThat(put("lee", "/api/items/" + id, body("A-1", "손잡이", 2)).message()).contains("이미 있습니다");
        assertThat(post("lee", "/api/items", body("A-2", "또", null)).status()).isEqualTo(409);
        assertThat(get("park", "/api/items?projectId=" + project).data()).hasSize(2);
    }

    @Test
    void whatCannotBeStoredIsRefusedWithItsName() {
        assertThat(post("lee", "/api/items", body(" ", "이름", null)).message()).isEqualTo("품목 코드을(를) 입력하세요.");
        assertThat(post("lee", "/api/items", body("x".repeat(51), "이름", null)).message()).contains("50자까지");
        assertThat(post("lee", "/api/items", body("A", "a\u0000b", null)).message()).contains("저장할 수 없는 글자");
        assertThat(post("lee", "/api/items", "{not json").status()).isEqualTo(400);
        assertThat(get("lee", "/api/items").message()).contains("projectId");
        assertThat(get("lee", "/api/nowhere").status()).isEqualTo(404);
        assertThat(delete("lee", "/api/items").status()).isEqualTo(405);
    }

    @Test
    void rolesAreKept() {
        assertThat(get(null, "/api/items?projectId=" + project).status()).isEqualTo(401);
        assertThat(get("stranger", "/api/items?projectId=" + project).status()).isEqualTo(403);
        assertThat(get("kim", "/api/items?projectId=nowhere").status()).isEqualTo(404);
        assertThat(post("park", "/api/items", body("A", "이름", null)).status()).isEqualTo(403);
        assertThat(post("park", "/api/items/copy?projectId=" + project, null).status()).isEqualTo(403);
    }

    @Test
    void copyingFollowsFlowMatAndNeverRemoves() {
        String local = item("SAME");
        flowMat.items(project, new SourceItem(project + "-1", "FM-1", "볼트", "EA", true, true),
            new SourceItem(project + "-2", "FM-2", "너트", "EA", false, true),
            new SourceItem(project + "-3", "SAME", "겹친 코드", "EA", false, true),
            new SourceItem(project + "-4", "FM-4", "단위 없음", "", false, true));
        Answer first = post("lee", "/api/items/copy?projectId=" + project, null);
        assertThat(first.data().path("added").asInt()).isEqualTo(2);
        assertThat(first.data().path("skipped")).hasSize(2);

        assertThat(post("lee", "/api/items/copy?projectId=" + project, null).data().path("unchanged").asInt()).isEqualTo(2);

        // FM-1 is renamed and FM-2 is gone from FlowMat; the local item stays as it is.
        flowMat.items(project, new SourceItem(project + "-1", "FM-1", "긴 볼트", "EA", true, true));
        assertThat(post("lee", "/api/items/copy?projectId=" + project, null).data().path("changed").asInt()).isEqualTo(2);
        var all = get("park", "/api/items?projectId=" + project).data();
        assertThat(all).hasSize(3);
        assertThat(all.get(0).path("itemName").asString()).isEqualTo("긴 볼트");
        assertThat(all.get(0).path("lotManaged").asBoolean()).isTrue();
        assertThat(all.get(1).path("active").asBoolean()).isFalse();
        assertThat(all.get(2).path("itemId").asString()).isEqualTo(local);
        assertThat(all.get(2).path("active").asBoolean()).isTrue();

        assertThat(put("lee", "/api/items/" + project + "-1", body("FM-1", "여기서 고침", 1)).message()).contains("FlowMat에서 고치세요");
    }

    @Test
    void copyingNeverTakesAnotherProjectsItem() {
        String first = project;
        flowMat.items(first, new SourceItem(first + "-1", "FM-1", "볼트", "EA", false, true));
        post("lee", "/api/items/copy?projectId=" + first, null);
        String second = first.substring(1) + "b";
        flowMat.member(second, "lee", "editor");
        flowMat.items(second, new SourceItem(first + "-1", "FM-1", "볼트", "EA", false, true));
        assertThat(post("lee", "/api/items/copy?projectId=" + second, null).data().path("skipped").get(0).asString()).contains("다른 프로젝트");
        assertThat(get("lee", "/api/items?projectId=" + first).data()).hasSize(1);
    }
}
