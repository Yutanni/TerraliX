package br.com.terralix.commands;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.ClaimArea;
import br.com.terralix.realestate.Sale;
import java.util.List;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

/** O contrato de uma venda, para ler na tela ou guardar como um livro assinado. */
final class ContractBook {

    private final CommandSupport support;
    private final EstateDesk desk;
    private final EstateText text;

    ContractBook(CommandSupport support, EstateDesk desk) {
        this.support = support;
        this.desk = desk;
        this.text = desk.text;
    }

    Book book(Sale sale) {
        return Book.book(title(sale), author(), pages(sale));
    }

    ItemStack item(Sale sale) {
        ItemStack item = new ItemStack(Material.WRITTEN_BOOK);
        item.editMeta(BookMeta.class, meta -> {
            meta.title(title(sale));
            meta.author(author());
            meta.addPages(pages(sale).toArray(Component[]::new));
        });
        return item;
    }

    private Component title(Sale sale) {
        return support.text("imobiliaria.contrato.titulo", unparsed("venda", String.valueOf(sale.id())));
    }

    private Component author() {
        return support.text("imobiliaria.servidor");
    }

    private List<Component> pages(Sale sale) {
        ClaimArea area = sale.area();
        World world = desk.context.server().getWorld(area.world());
        TagResolver about = TagResolver.resolver(unparsed("venda", String.valueOf(sale.id())),
                unparsed("terreno", sale.place()), unparsed("data", CommandSupport.date(sale.soldAt())),
                unparsed("vendedor", sale.official() ? text.serverName() : support.name(sale.seller())),
                unparsed("comprador", support.name(sale.buyer())),
                unparsed("preco", text.money(sale.price())), unparsed("imposto", text.money(sale.tax())),
                unparsed("blocos", String.valueOf(area.blocks())), unparsed("mundo", world == null ? "?" : world.getName()),
                unparsed("de", area.minX() + ", " + area.minZ()), unparsed("ate", area.maxX() + ", " + area.maxZ()),
                component("tipo", support.text("imobiliaria.tipo." + sale.kind().id())));
        return List.of(support.text("imobiliaria.contrato.pagina-partes", about),
                support.text("imobiliaria.contrato.pagina-terreno", about),
                support.text("imobiliaria.contrato.pagina-valores", about));
    }
}
