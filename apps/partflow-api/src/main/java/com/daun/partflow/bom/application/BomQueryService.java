package com.daun.partflow.bom.application;

import com.daun.partflow.bom.api.ExplodeNode;
import com.daun.partflow.bom.api.WhereUsedResponse;
import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.infra.BomMapper;
import com.daun.partflow.bom.infra.ExplodeRow;
import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.Spec;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.master.infra.SpecRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 정전개(FR-BOM-04)와 역전개(FR-BOM-05). 재귀 조회는 MyBatis, 트리 조립은 여기서 한다. */
@Service
@Transactional(readOnly = true)
public class BomQueryService {

    private final BomMapper bomMapper;
    private final ItemRepository itemRepository;
    private final SpecRepository specRepository;
    private final BusinessClock businessClock;
    private final BomProperties properties;

    public BomQueryService(BomMapper bomMapper, ItemRepository itemRepository, SpecRepository specRepository,
            BusinessClock businessClock, BomProperties properties) {
        this.properties = properties;
        this.bomMapper = bomMapper;
        this.itemRepository = itemRepository;
        this.specRepository = specRepository;
        this.businessClock = businessClock;
    }

    /**
     * @param specCode 없으면 모든 옵션 행을 포함한다(노드의 optionCode로 구분)
     * @param date     없으면 업무 시각의 오늘
     */
    public ExplodeNode explode(String itemCode, String specCode, LocalDate date) {
        Item root = findItem(itemCode);
        Long specId = specCode == null || specCode.isBlank() ? null
                : specRepository.findBySpecCode(specCode).map(Spec::getId)
                        .orElseThrow(() -> BusinessException.notFound("사양", specCode));
        LocalDate baseDate = date == null ? businessClock.today() : date;

        if (properties.explodeStrategy() == BomProperties.ExplodeStrategy.MEMORY) {
            return MemoryBomExploder.explode(root.getItemCode(), root.getName(), root.getItemType().name(),
                    root.getId(), bomMapper.findApplicableEdges(specId, baseDate), BomCycleChecker.MAX_DEPTH);
        }
        List<ExplodeRow> rows = bomMapper.explode(root.getId(), specId, baseDate, BomCycleChecker.MAX_DEPTH);
        return toTree(root, rows);
    }

    public List<WhereUsedResponse> whereUsed(String itemCode) {
        Item item = findItem(itemCode);
        return bomMapper.whereUsed(item.getId(), businessClock.today(), BomCycleChecker.MAX_DEPTH).stream()
                .map(WhereUsedResponse::of)
                .toList();
    }

    /**
     * 평면 행을 트리로 조립한다. 행은 레벨 순으로 오므로 부모 노드가 항상 먼저 만들어져 있다.
     * 부모는 path에서 마지막 bom id를 뗀 값으로 찾는다.
     */
    private ExplodeNode toTree(Item root, List<ExplodeRow> rows) {
        ExplodeNode rootNode = new ExplodeNode(root.getItemCode(), root.getName(), root.getItemType().name(),
                0, 1, 1, null, new ArrayList<>());
        Map<String, ExplodeNode> nodeByPath = new HashMap<>();
        for (ExplodeRow row : rows) {
            ExplodeNode node = new ExplodeNode(row.getItemCode(), row.getName(), row.getItemType(), row.getLevel(),
                    row.getQtyPer(), row.getTotalQty(), row.getOptionCode(), new ArrayList<>());
            nodeByPath.put(row.getPath(), node);
            int cut = row.getPath().lastIndexOf('/');
            ExplodeNode parent = cut < 0 ? rootNode : nodeByPath.get(row.getPath().substring(0, cut));
            parent.children().add(node);
        }
        return rootNode;
    }

    private Item findItem(String itemCode) {
        return itemRepository.findByItemCode(itemCode)
                .orElseThrow(() -> BusinessException.notFound("품목", itemCode));
    }
}
