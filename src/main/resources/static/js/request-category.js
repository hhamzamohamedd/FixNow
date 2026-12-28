// Shows only the catalog items that belong to the chosen category.
(function () {
    var select = document.getElementById("serviceId");
    if (!select) return;
    var groups = Array.prototype.slice.call(select.querySelectorAll("optgroup"));
    var radios = Array.prototype.slice.call(document.querySelectorAll("input[name='category']"));

    function update() {
        var checked = radios.filter(function (radio) { return radio.checked; })[0];
        var chosen = select.value;
        groups.forEach(function (group) { group.remove(); });
        groups.forEach(function (group) {
            if (checked && group.dataset.category === checked.value) select.appendChild(group);
        });
        select.value = chosen;
        if (select.selectedIndex < 0) select.value = "";
    }

    // Remember a preselected item before the groups are moved.
    var initial = select.value;
    radios.forEach(function (radio) { radio.addEventListener("change", update); });
    update();
    if (initial) select.value = initial;
})();
