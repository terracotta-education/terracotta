import { beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";

const pushMock = vi.fn();

vi.mock("vue-router", () => ({
  useRoute: () => ({ params: { experimentId: "1" } }),
  useRouter: () => ({ push: pushMock }),
  onBeforeRouteUpdate: vi.fn()
}));

vi.mock("sweetalert2", () => ({
  default: {
    fire: vi.fn().mockResolvedValue({ isConfirmed: true })
  }
}));

vi.mock("@/services", () => ({
  conditionService: {
    create: vi.fn(),
    updateAll: vi.fn(),
    delete: vi.fn()
  },
  experimentService: {
    update: vi.fn()
  },
  exposuresService: {
    createExposures: vi.fn()
  },
  groupsService: {
    createAndAssignGroups: vi.fn()
  }
}));

import Swal from "sweetalert2";
import {
  conditionService,
  experimentService,
  exposuresService,
  groupsService
} from "@/services";
import { experiment as experimentModule } from "@/store/experiment.module";
import { navigation as navigationModule } from "@/store/navigation.module";
import { mountComponent } from "@/test-utils/mount";
import Conditions from "./Conditions.vue";

function flushPromises() {
  return new Promise(resolve => setTimeout(resolve));
}

describe("DesignConditions", () => {
  let pinia;
  let experimentStore;

  beforeEach(() => {
    pinia = createPinia();
    setActivePinia(pinia);

    experimentStore = experimentModule();
    navigationModule();

    experimentStore.setExperiment({
      experimentId: 1,
      exposureType: "NOSET",
      distributionType: "NOSET",
      conditions: [
        { experimentId: 1, conditionId: 1, name: "Condition 1", defaultCondition: true },
        { experimentId: 1, conditionId: 2, name: "Condition 2", defaultCondition: false }
      ]
    });

    vi.clearAllMocks();
    conditionService.updateAll.mockResolvedValue({ status: 200 });
  });

  function mount() {
    return mountComponent(Conditions, { pinia });
  }

  it("renders one name field per existing condition, in the order the API returns them", () => {
    const wrapper = mount();

    const fields = wrapper.findAllComponents({ name: "VTextField" });
    expect(fields).toHaveLength(2);
    expect(fields[0].props("modelValue")).toBe("Condition 1");
    expect(fields[1].props("modelValue")).toBe("Condition 2");
  });

  it("shows a delete button per condition (after the first) when deletion is allowed", () => {
    const wrapper = mount();

    expect(wrapper.findAll(".delete_condition")).toHaveLength(1);
  });

  it("hides delete buttons once the experiment is beyond the NOSET exposure type", () => {
    experimentStore.setExperiment({
      experimentId: 1,
      exposureType: "BETWEEN",
      distributionType: "EVEN",
      conditions: experimentStore.experiment.conditions
    });

    const wrapper = mount();

    expect(wrapper.findAll(".delete_condition")).toHaveLength(0);
    expect(wrapper.text()).toMatch(/not able to\s+delete conditions/);
  });

  it("adds a new condition when 'Add another condition' is clicked", async () => {
    conditionService.create.mockResolvedValue({
      experimentId: 1,
      conditionId: 3,
      name: ""
    });

    const wrapper = mount();

    await wrapper.find(".add_condition").trigger("click");
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(conditionService.create).toHaveBeenCalledWith(1);
    expect(wrapper.findAllComponents({ name: "VTextField" })).toHaveLength(3);
  });

  it("flags a validation error and blocks save when two conditions share a name", async () => {
    experimentStore.experiment.conditions[1].name = "Condition 1";

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.find("form").trigger("submit");
    await flushPromises();

    expect(conditionService.updateAll).not.toHaveBeenCalled();
    expect(Swal.fire).toHaveBeenCalledWith(
      expect.stringContaining("Multiple conditions have the same name.")
    );
  });

  it("clears the other field's duplicate error once a name stops matching it", async () => {
    const wrapper = mountComponent(Conditions, { pinia, attachTo: document.body });
    await flushPromises();

    const fields = () => wrapper.findAllComponents({ name: "VTextField" });
    const secondInput = wrapper.findAll("input")[1];

    // typing "Condition 12" passes through "Condition 1", a duplicate of the first name
    await secondInput.setValue("Condition 1");
    await flushPromises();
    await vi.waitFor(() => expect(fields()[0].classes()).toContain("v-input--error"));

    await secondInput.setValue("Condition 12");
    await flushPromises();

    await vi.waitFor(() => {
      expect(fields()[0].classes()).not.toContain("v-input--error");
      expect(fields()[1].classes()).not.toContain("v-input--error");
    });

    wrapper.unmount();
  });

  it("saves conditions and navigates to the experiment-type step on submit", async () => {
    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.find("form").trigger("submit");
    await flushPromises();

    expect(conditionService.updateAll).toHaveBeenCalledWith(
      experimentStore.experiment.conditions
    );
    expect(pushMock).toHaveBeenCalledWith({ name: "ExperimentDesignType" });
  });

  it("navigates straight to the summary step for a single-condition experiment and flips it to BETWEEN/EVEN", async () => {
    experimentStore.setExperiment({
      experimentId: 1,
      exposureType: "NOSET",
      distributionType: "NOSET",
      conditions: [
        { experimentId: 1, conditionId: 1, name: "Only condition", defaultCondition: false }
      ]
    });
    experimentService.update.mockResolvedValue({ status: 200 });

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.find("form").trigger("submit");
    await flushPromises();

    expect(experimentStore.experiment.conditions[0].defaultCondition).toBe(true);
    expect(experimentService.update).toHaveBeenCalledWith(
      expect.objectContaining({ exposureType: "BETWEEN", distributionType: "EVEN" })
    );
    expect(pushMock).toHaveBeenCalledWith({ name: "ExperimentDesignSummary" });
  });

  it("runs the single-condition setup once when Next is submitted twice, disabling Next meanwhile", async () => {
    experimentStore.setExperiment({
      experimentId: 1,
      exposureType: "NOSET",
      distributionType: "NOSET",
      conditions: [
        { experimentId: 1, conditionId: 1, name: "Only condition", defaultCondition: false }
      ]
    });

    let resolveUpdateAll;
    conditionService.updateAll.mockReturnValue(
      new Promise(resolve => {
        resolveUpdateAll = resolve;
      })
    );
    experimentService.update.mockResolvedValue({ status: 200 });

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    wrapper.find("form").trigger("submit");
    wrapper.find("form").trigger("submit");
    await wrapper.vm.$nextTick();

    const nextButton = wrapper
      .findAllComponents({ name: "VBtn" })
      .find(btn => btn.text().includes("Next"));

    expect(conditionService.updateAll).toHaveBeenCalledTimes(1);
    expect(nextButton.props("loading")).toBe(true);
    expect(nextButton.props("disabled")).toBe(true);

    resolveUpdateAll({ status: 200 });
    await flushPromises();

    expect(conditionService.updateAll).toHaveBeenCalledTimes(1);
    expect(exposuresService.createExposures).toHaveBeenCalledTimes(1);
    expect(groupsService.createAndAssignGroups).toHaveBeenCalledTimes(1);
    expect(pushMock).toHaveBeenCalledTimes(1);
    expect(nextButton.props("loading")).toBe(false);
  });

  it("creates one condition when 'Add another condition' is double clicked", async () => {
    let resolveCreate;
    conditionService.create.mockReturnValue(
      new Promise(resolve => {
        resolveCreate = resolve;
      })
    );

    const wrapper = mount();

    const addButton = wrapper.findComponent(".add_condition");
    addButton.trigger("click");
    addButton.trigger("click");
    await wrapper.vm.$nextTick();

    expect(conditionService.create).toHaveBeenCalledTimes(1);
    expect(addButton.props("disabled")).toBe(true);

    resolveCreate({ experimentId: 1, conditionId: 3, name: "" });
    await flushPromises();
    await wrapper.vm.$nextTick();

    expect(conditionService.create).toHaveBeenCalledTimes(1);
    expect(wrapper.findAllComponents({ name: "VTextField" })).toHaveLength(3);
    expect(addButton.props("disabled")).toBe(false);
  });

  it("deletes a non-default condition after confirming", async () => {
    conditionService.delete.mockResolvedValue({ status: 200 });

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.find(".delete_condition").trigger("click");
    await flushPromises();

    expect(conditionService.delete).toHaveBeenCalledWith(
      expect.objectContaining({ conditionId: 2 })
    );
  });

  it("refuses to delete the default condition", async () => {
    experimentStore.experiment.conditions = [
      { experimentId: 1, conditionId: 1, name: "Condition 1", defaultCondition: true },
      { experimentId: 1, conditionId: 2, name: "Condition 2", defaultCondition: true }
    ];

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.find(".delete_condition").trigger("click");
    await flushPromises();

    expect(Swal.fire).toHaveBeenCalledWith(
      "You are attempting to delete the default condition. You must set another condition as default first."
    );
    expect(conditionService.delete).not.toHaveBeenCalled();
  });

  it("creates default conditions on mount when the experiment has none yet", async () => {
    conditionService.create.mockResolvedValue({
      experimentId: 1,
      conditionId: 100,
      name: ""
    });
    experimentStore.setExperiment({
      experimentId: 1,
      exposureType: "NOSET",
      conditions: []
    });

    mount();
    await flushPromises();

    expect(conditionService.create).toHaveBeenCalledTimes(2);
  });

  it("saveExit skips saving and navigates away when every condition name is blank", async () => {
    experimentStore.experiment.conditions.forEach(c => (c.name = "   "));

    const wrapper = mount();
    await wrapper.vm.$nextTick();

    await wrapper.vm.saveExit();
    await flushPromises();

    expect(conditionService.updateAll).not.toHaveBeenCalled();
    expect(pushMock).toHaveBeenCalledWith({
      name: "Home",
      params: { experimentId: 1 }
    });
  });
});
