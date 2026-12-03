package br.com.shiroshima.budgiebackend.services;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import br.com.shiroshima.budgiebackend.models.*;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import br.com.shiroshima.budgiebackend.dtos.transaction.RecentTransactionDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletListingDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletRegisterDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletResponseDTO;
import br.com.shiroshima.budgiebackend.dtos.wallet.WalletUpdateDTO;
import br.com.shiroshima.budgiebackend.exceptions.ResourceNotFoundException;
import br.com.shiroshima.budgiebackend.exceptions.ReportGenerationException;
import br.com.shiroshima.budgiebackend.mappers.TransactionMapper;
import br.com.shiroshima.budgiebackend.mappers.WalletMapper;
import br.com.shiroshima.budgiebackend.models.enums.TransactionType;
import br.com.shiroshima.budgiebackend.models.enums.WalletRole;
import br.com.shiroshima.budgiebackend.repositories.CategoryRepository;
import br.com.shiroshima.budgiebackend.repositories.TransactionRepository;
import br.com.shiroshima.budgiebackend.repositories.WalletMemberRepository;
import br.com.shiroshima.budgiebackend.repositories.WalletRepository;
import br.com.shiroshima.budgiebackend.repositories.projections.WalletBalance;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Service
@Validated
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository repo;
    private final WalletMapper mapper;
    private final TransactionMapper transactionMapper;
    private final UserService userService;
    private final TransactionRepository transactionRepo;
    private final WalletMemberRepository walletMemberRepo;
    // Repo e não CategoryService pq o CategoryService já depende deste service (ciclo de bean)
    private final CategoryRepository categoryRepo;

    // Toda carteira nasce com essas, cor em hex sem o #
    private record DefaultCategory(String name, TransactionType type, String color) {}

    private static final List<DefaultCategory> DEFAULT_CATEGORIES = List.of(
        new DefaultCategory("Salário", TransactionType.INCOME, "2563eb"),
        new DefaultCategory("Outras receitas", TransactionType.INCOME, "0891b2"),
        new DefaultCategory("Alimentação", TransactionType.EXPENSE, "dc2626"),
        new DefaultCategory("Moradia", TransactionType.EXPENSE, "ea580c"),
        new DefaultCategory("Transporte", TransactionType.EXPENSE, "ca8a04"),
        new DefaultCategory("Saúde", TransactionType.EXPENSE, "db2777"),
        new DefaultCategory("Lazer", TransactionType.EXPENSE, "7c3aed"),
        new DefaultCategory("Outras despesas", TransactionType.EXPENSE, "64748b")
    );

    // Métodos internos

    public Wallet fetchById(Long id) {
        return repo.findByIdAndActive(id, true).orElseThrow(() -> new ResourceNotFoundException("Carteira não encontrada"));
    }

    public List<Wallet> fetchUserWallets() {
        return walletMemberRepo.findByUserIdAndWalletActive(userService.fetchAuthenticatedUser().getId(), true)
        .stream()
        .map(WalletMember::getWallet)
        .toList();
    }

    public void checkAccess(Wallet wallet) {
        if (!walletMemberRepo.existsByWalletIdAndUserId(wallet.getId(), userService.fetchAuthenticatedUser().getId())) {
            throw new AccessDeniedException("Você não tem acesso a esta carteira");
        }
    }

    public WalletRole fetchRole(Wallet wallet) {
        Long userId = userService.fetchAuthenticatedUser().getId();
        if (wallet.getOwner().getId().equals(userId)) {
            return WalletRole.OWNER;
        }

        return walletMemberRepo.findByWalletIdAndUserId(wallet.getId(), userId)
            .map(WalletMember::getRole)
            .orElseThrow(() -> new AccessDeniedException("Você não tem acesso a esta carteira"));
    }

    public void checkOwner(Wallet wallet) {
        if (!wallet.getOwner().getId().equals(userService.fetchAuthenticatedUser().getId())) {
            throw new AccessDeniedException("Apenas o dono pode alterar esta carteira");
        }
    }

    @Transactional
    public void deactivateWallet(Wallet wallet) {
        wallet.setActive(false);
        repo.save(wallet);
        transactionRepo.deactivateByWalletId(wallet.getId());
        categoryRepo.deactivateByWalletId(wallet.getId());
    }

    public List<Transaction> fetchMonthTransactions(Long walletId, YearMonth month) {
        checkAccess(fetchById(walletId));

        LocalDateTime startAt = month.atDay(1).atStartOfDay();
        LocalDateTime endAt = month.plusMonths(1).atDay(1).atStartOfDay();

        return transactionRepo.search(walletId, null, null, startAt, endAt, Pageable.unpaged(Sort.by("date")))
            .getContent();
    }

    // Métodos externos

    // Transactional porque são duas escritas
    @Transactional
    public WalletResponseDTO registerWallet(@Valid WalletRegisterDTO data) {
        User owner = userService.fetchAuthenticatedUser();

        Wallet newWallet = mapper.toEntity(data, owner);
        repo.save(newWallet);
        walletMemberRepo.save(new WalletMember(newWallet, owner, WalletRole.OWNER));
        categoryRepo.saveAll(DEFAULT_CATEGORIES.stream()
            .map(d -> new Category(newWallet, d.name(), d.type(), d.color(), null))
            .toList());

        return mapper.toResponse(newWallet);
    }

    public byte[] getMonthlyReport(Long walletId, YearMonth month) {

        List<Transaction> transactions = fetchMonthTransactions(walletId, month);

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(';')
                .setHeader("Data", "Tipo", "Categoria", "Descrição", "Valor", "Lançado por")
                .get();

        StringWriter out = new StringWriter();
        out.write('\uFEFF');

        try (CSVPrinter printer = new CSVPrinter(out, format)) {
            for (Transaction t : transactions) {
                printer.printRecord(
                        t.getDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                        t.getType() == TransactionType.INCOME ? "Entrada" : "Saída",
                        t.getCategory() != null ? t.getCategory().getName() : "",
                        t.getDescription(),
                        t.getValue().toPlainString().replace('.', ','),
                        t.getCreatedBy().getName()
                );
            }
        } catch (IOException e) {
            throw new ReportGenerationException("Não foi possível gerar o relatório", e);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private List<WalletListingDTO> toListings(List<Wallet> wallets) {
        if (wallets.isEmpty()) {
            return List.of();
        }

        List<Long> walletIds = wallets.stream().map(Wallet::getId).toList();
        Long userId = userService.fetchAuthenticatedUser().getId();

        List<WalletMember> members = walletMemberRepo.findByWalletIdIn(walletIds);

        Map<Long, List<String>> membersByWallet = members
        .stream()
        .collect(Collectors.groupingBy(
            member -> member.getWallet().getId(),
            Collectors.mapping(member -> member.getUser().getName(), Collectors.toList())
        ));

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime monthEnd = monthStart.plusMonths(1);

        Map<Long, WalletRole> roleByWallet = members
        .stream()
        .filter(member -> member.getUser().getId().equals(userId))
        .collect(Collectors.toMap(member -> member.getWallet().getId(), WalletMember::getRole));

        Map<Long, WalletBalance> totalsByWallet = transactionRepo.sumBalanceByWalletIds(walletIds, monthStart, monthEnd)
        .stream()
        .collect(Collectors.toMap(WalletBalance::walletId, Function.identity()));

        return wallets.stream()
        .map(wallet -> mapper.toListing(
            wallet,
            membersByWallet.getOrDefault(wallet.getId(), List.of()),
            totalsByWallet.getOrDefault(wallet.getId(), WalletBalance.empty(wallet.getId())),
            wallet.getOwner().getId().equals(userId) ? WalletRole.OWNER : roleByWallet.get(wallet.getId())
        ))
        .toList();
    }

    public List<WalletListingDTO> getWallets() {
        return toListings(fetchUserWallets());
    }

    public List<RecentTransactionDTO> getRecentTransactions() {
        List<Long> walletIds = fetchUserWallets().stream().map(Wallet::getId).toList();

        if (walletIds.isEmpty()) {
            return List.of();
        }

        return transactionRepo.findTop10ByWalletIdInAndActiveOrderByDateDescCreatedAtDesc(walletIds, true)
        .stream()
        .map(transactionMapper::toRecent)
        .toList();
    }

    public WalletListingDTO getWallet(Long id) {
        Wallet wallet = fetchById(id);
        checkAccess(wallet);
        return toListings(List.of(wallet)).getFirst();
    }

    public WalletResponseDTO updateWallet(Long id, @Valid WalletUpdateDTO data) {
        Wallet old = fetchById(id);
        checkOwner(old);

        mapper.updateEntity(old, data);
        repo.save(old);
        return mapper.toResponse(old);
    }

    @Transactional
    public void removeWallet(Long id) {
        Wallet wallet = fetchById(id);
        checkOwner(wallet);
        deactivateWallet(wallet);
    }

}
